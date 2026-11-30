package cm.ngscan.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Compteur par photo / image : segmentation (Otsu / adaptatif / couleur),
 * morphologie, composantes connexes, correction des objets collés par surface de référence,
 * puis indice de confiance.
 *
 * L'image passée doit être réduite (~640 px de côté) : la précision reste bonne et le
 * traitement tient sous 150 ms sur un téléphone d'entrée de gamme.
 */
public final class Counter {

    /** Analyse complète avec repli automatique sur le seuillage adaptatif si Otsu échoue. */
    public static Result analyze(Rgb rgb, Params p) {
        long t0 = System.currentTimeMillis();
        Result r = process(rgb, p, false);
        r.costMs = System.currentTimeMillis() - t0;
        return r;
    }

    /** Analyse rapide pour la vidéo. */
    public static Result analyzeFast(Rgb rgb, Params p) {
        long t0 = System.currentTimeMillis();
        Result r = process(rgb, p, true);
        r.costMs = System.currentTimeMillis() - t0;
        return r;
    }

    /**
     * Stratégie : Otsu d'abord. Si le résultat est incertain (éclairage inégal, fond
     * dégradé), on retente en seuillage adaptatif et on garde le plus homogène.
     */
    private static Result process(Rgb rgb, Params p, boolean fast) {
        Result a = analyzeInternal(rgb, p, fast);
        // Signal d'éclairage inégal : séparation d'Otsu faible mais variance inter-classes
        // réelle (deux populations existent, c'est la lumière qui varie).
        boolean unevenSignal = a.otsuSep > 0 && a.otsuSep < 0.72
                && a.otsuBetween > 900 && a.brightnessHint > 0;
        boolean failed = a.confidence == Result.RED && (a.count == 0 || unevenSignal);
        if ("auto".equals(p.mode) && failed) {
            Params p2 = p.copy();
            p2.mode = "adaptive";
            Result b = analyzeInternal(rgb, p2, fast);
            boolean bOk = b.confidence < Result.RED && b.count > 0;
            if (bOk) {
                b.reasons.add(0, "Seuillage adaptatif utilisé (éclairage inégal).");
                return b;
            }
        }
        return a;
    }

    private static Result analyzeInternal(Rgb rgb, Params p, boolean fast) {
        Result res = new Result();
        // 1) niveaux de gris + réduction
        Gray g = Gray.fromRgb(rgb);
        if (Math.max(g.w, g.h) > 640) g = g.downscale(640);
        // 2) prétraitement
        Gray blur = ImgProc.blur3(g);
        double brightness = mean(g);
        boolean uneven = unevenLighting(g);
        // Le seuillage adaptatif gère déjà le gradient de lumière : CLAHE réservé à Otsu
        if (uneven && !"adaptive".equals(p.mode)) blur = ImgProc.clahe(blur);

        // 3) segmentation
        ImgProc.Mask mask;
        double otsuSep = 0;
        double otsuBetween = 0;
        if ("color".equals(p.mode)) {
            Rgb small = Math.max(rgb.w, rgb.h) > 640 ? rgb.downscale(640) : rgb;
            mask = hsvMask(small, p);
        } else if ("adaptive".equals(p.mode)) {
            // gradient de lumière : CLAHE (fait plus haut) puis seuil adaptatif
            int block = Math.max(p.adaptBlock, (blur.w / 8) | 1);
            mask = ImgProc.adaptiveThreshold(blur, block, Math.max(p.adaptC, 7), p.darkObjects);
        } else {
            ImgProc.OtsuResult o = ImgProc.otsu(blur);
            otsuSep = o.separability;
            otsuBetween = o.betweenVariance;
            boolean dark = p.darkObjects || !p.lightObjects;
            mask = ImgProc.threshold(blur, o.threshold, dark);
            // garde-fou : si le fond est minoritaire, on inverse
            double fg = mask.count() / (double) (mask.w * mask.h);
            if (fg > 0.85) {
                mask = invert(mask);
                dark = !dark;
            }
            res.reasons.add("Seuil Otsu " + o.threshold + (dark ? " (objets sombres)" : " (objets clairs)"));
        }

        // 4) morphologie : ouverture + fermeture
        int r0 = Math.max(1, p.morphRadius);
        if ("adaptive".equals(p.mode)) r0 = Math.max(r0, 3);
        mask = ImgProc.clean(mask, r0);
        res.mask = mask;

        // 5) composantes connexes
        int minA = Math.max(12, p.minArea);
        List<BlobAnalyzer.Blob> blobs = BlobAnalyzer.components(mask, minA, 0, Math.max(1, mask.w / 30));
        // filtre : exclure les blobs trop allongés (bandes de fond) ou trop petits
        List<BlobAnalyzer.Blob> kept = new ArrayList<>();
        for (BlobAnalyzer.Blob b : blobs) {
            // rejette uniquement les traits très fins (joints, rayures) ; garde les files d'objets
            if (Math.min(b.width(), b.height()) <= 2) continue;
            if (b.fillRatio() < 0.12) continue; // contour bruité
            if (b.area > 0.55 * (long) mask.w * mask.h) continue; // bande de fond
            kept.add(b);
        }
        blobs = kept;
        double median = BlobAnalyzer.flagSizeAnomalies(blobs);

        // 6) estimation des objets collés par la surface de référence
        int rawCount = blobs.size();
        int extra = 0;
        double refArea = p.refArea > 0 ? p.refArea : median;
        // auto-ajustement : si la majorité des taches est un peu plus grande que la référence
        // (mesure de calibration faite à une autre distance / autre nettoyage), on s'aligne.
        if (p.refArea > 0 && median > p.refArea * 1.05 && median < p.refArea * 1.7) refArea = median;
        // référence robuste : médiane des taches complètes (celles qui touchent le bord sont partielles)
        double cleanMedian = medianOfComplete(blobs);
        if (p.refArea <= 0 && cleanMedian > 0) refArea = cleanMedian;
        if (refArea > 0) {
            for (BlobAnalyzer.Blob b : blobs) {
                if (b.touchingEdge) continue;
                if (b.area >= refArea * 1.55) {
                    int n = (int) Math.round((b.area / refArea - 1.0) * 0.92) + 1;
                    if (n > 1) extra += n - 1;
                }
            }
        }
        res.medianArea = median;
        res.rawCount = rawCount;
        res.splitCount = Math.max(0, extra);
        res.count = rawCount + res.splitCount;
        res.blobs.addAll(blobs);
        res.coverage = mask.count() / (double) (mask.w * mask.h);

        // 7) indice de confiance
        double dev = 0;
        if (blobs.size() >= 2 && median > 0) {
            double s = 0;
            for (BlobAnalyzer.Blob b : blobs) s += Math.abs(b.area - median) / median;
            dev = s / blobs.size();
        }
        res.deviation = dev;
        res.otsuSep = otsuSep;
        res.otsuBetween = otsuBetween;
        res.brightnessHint = brightness;
        double amb = res.ambiguousRatio();
        int score = 0;
        // Cas refusés : l'app doit afficher « incertain » plutôt qu'un faux chiffre.
        // (a) fond et objets ne forment pas deux populations séparables (séparation d'Otsu faible)
        if (otsuSep > 0 && otsuSep < 0.62) {
            res.count = 0;
            res.confidence = Result.RED;
            res.reasons.clear();
            res.reasons.add("Contraste insuffisant entre objets et fond : pas de chiffre fiable. Isolez les objets, changez le fond, rapprochez-vous ou activez la calibration.");
            return res;
        }
        // (b) taches de tailles incohérentes : le seuillage mélange objets et ombres/reflets
        if (dev > 0.75 && blobs.size() >= 5 && res.coverage < 0.5) {
            res.count = 0;
            res.confidence = Result.RED;
            res.reasons.clear();
            res.reasons.add("Taches de tailles incohérentes (" + blobs.size() + " zones) : ombres, reflets ou fond encombré. Aucun chiffre fiable : rapprochez-vous, isolez les objets ou activez la calibration.");
            return res;
        }
        if (blobs.size() < 3) {
            res.confidence = Result.RED;
            res.reasons.add("Trop peu d'objets détectés pour être fiable (" + blobs.size() + ").");
            return res;
        }
        if (otsuSep > 0 && otsuSep < 0.72) { score++; res.reasons.add("Fond et objets peu contrastés (séparation " + fmt(otsuSep) + ")."); }
        if (dev > 0.30) { score++; res.reasons.add("Objets de tailles très différentes (dispersion " + fmt(dev) + ")."); }
        int odd = 0;
        for (BlobAnalyzer.Blob b : blobs) if (b.big || b.small) odd++;
        double oddR = blobs.isEmpty() ? 0 : odd / (double) blobs.size();
        if (oddR > 0.25) { score++; res.reasons.add((int) Math.round(oddR * 100) + " % d'objets de taille douteuse (collés ou partiels)."); }
        if (amb > 0.6) { score++; res.reasons.add("Beaucoup d'objets touchent le bord de l'image : reculez ou élargissez le cadre."); }
        if (res.coverage > 0.55) { score++; res.reasons.add("Objets très serrés ou fond encombré."); }
        if (res.splitCount > 0) { score++; res.reasons.add(res.splitCount + " objet(s) estimé(s) par surface (collés)."); }
        if (brightness < 40 || brightness > 235) { score++; res.reasons.add("Lumière limite (" + Math.round(brightness) + "/255)."); }
        res.confidence = score == 0 ? Result.GREEN : (score <= 2 ? Result.ORANGE : Result.RED);
        if (score == 0) res.reasons.add("Résultat stable et homogène.");
        return res;
    }

    private static double medianOfComplete(List<BlobAnalyzer.Blob> blobs) {
        List<Long> areas = new ArrayList<>();
        for (BlobAnalyzer.Blob b : blobs) if (!b.touchingEdge) areas.add((long) b.area);
        if (areas.isEmpty()) return 0;
        java.util.Collections.sort(areas);
        int n = areas.size();
        return n % 2 == 1 ? areas.get(n / 2) : (areas.get(n / 2 - 1) + areas.get(n / 2)) / 2.0;
    }

    // ------------------------------------------------------------------ outils

    private static double mean(Gray g) {
        long s = 0;
        for (byte b : g.p) s += b & 0xFF;
        return s / (double) g.p.length;
    }

    /** Détecte un éclairage inégal en comparant l'écart de luminosité entre quadrants. */
    static boolean unevenLighting(Gray g) {
        int w = g.w, h = g.h;
        double[] q = new double[4];
        int[] c = new int[4];
        for (int y = 0; y < h; y++) {
            int qi = (y < h / 2) ? 0 : 2;
            for (int x = 0; x < w; x++) {
                int k = qi + (x < w / 2 ? 0 : 1);
                q[k] += g.p[y * w + x] & 0xFF;
                c[k]++;
            }
        }
        double mn = 255, mx = 0;
        for (int i = 0; i < 4; i++) {
            double m = c[i] == 0 ? 0 : q[i] / c[i];
            mn = Math.min(mn, m);
            mx = Math.max(mx, m);
        }
        return mx - mn > 48;
    }

    private static ImgProc.Mask invert(ImgProc.Mask m) {
        ImgProc.Mask o = new ImgProc.Mask(m.w, m.h);
        for (int i = 0; i < m.p.length; i++) o.p[i] = (byte) (m.p[i] == 0 ? 255 : 0);
        return o;
    }

    /** Filtre HSV (objets colorés : tomates, savons, casiers...). */
    public static ImgProc.Mask hsvMask(Rgb rgb, Params p) {
        ImgProc.Mask m = new ImgProc.Mask(rgb.w, rgb.h);
        for (int i = 0; i < rgb.p.length; i++) {
            int c = rgb.p[i];
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
            float v = mx / 255f;
            float s = mx == 0 ? 0 : (mx - mn) / (float) mx;
            float h;
            if (mx == mn) h = 0;
            else if (mx == r) h = (60f * ((g - b) / (float) (mx - mn)) + 360) % 360;
            else if (mx == g) h = 60f * ((b - r) / (float) (mx - mn)) + 120;
            else h = 60f * ((r - g) / (float) (mx - mn)) + 240;
            boolean inHue = p.hueMin <= p.hueMax ? (h >= p.hueMin && h <= p.hueMax)
                    : (h >= p.hueMin || h <= p.hueMax); // plage qui traverse 0°
            boolean on = inHue && s >= p.satMin && v >= p.valMin;
            m.p[i] = (byte) (on ? 255 : 0);
        }
        return m;
    }

    private static String fmt(double d) {
        return String.format(java.util.Locale.US, "%.2f", d);
    }

    // ------------------------------------------------------- vote multi-images

    /**
     * Fusionne les comptages de plusieurs images consécutives : retient la valeur la plus
     * fréquente (mode) si elle est stable, sinon marque le résultat incertain.
     */
    public static Result vote(List<Result> frames, Params p) {
        if (frames.isEmpty()) {
            Result r = new Result();
            r.confidence = Result.RED;
            r.reasons.add("Aucune image analysée.");
            return r;
        }
        List<Result> sorted = new ArrayList<>(frames);
        java.util.Collections.sort(sorted, (a, b) -> Integer.compare(a.count, b.count));
        Result med = sorted.get(sorted.size() / 2);
        java.util.Map<Integer, Integer> freq = new java.util.HashMap<>();
        for (Result r : frames) freq.put(r.count, freq.getOrDefault(r.count, 0) + 1);
        int mode = 0, modeN = 0;
        for (java.util.Map.Entry<Integer, Integer> e : freq.entrySet()) {
            if (e.getValue() > modeN || (e.getValue() == modeN && e.getKey() == med.count)) {
                mode = e.getKey();
                modeN = e.getValue();
            }
        }
        Result out = new Result();
        out.count = med.count;
        out.rawCount = med.rawCount;
        out.splitCount = med.splitCount;
        out.medianArea = med.medianArea;
        out.coverage = med.coverage;
        out.deviation = med.deviation;
        out.confidence = med.confidence;
        out.reasons.addAll(med.reasons);
        out.blobs.addAll(med.blobs);
        out.mask = med.mask;
        boolean stable = modeN >= Math.max(3, p.stableVotes);
        if (!stable) {
            out.confidence = Math.max(out.confidence, Result.ORANGE);
            out.reasons.add("Résultat instable sur " + frames.size() + " images (valeurs : " + freq.keySet() + ").");
        } else {
            out.count = mode;
            out.reasons.add("Stable sur " + modeN + "/" + frames.size() + " images.");
            if (modeN >= frames.size() - 1) out.confidence = Result.GREEN;
        }
        if (out.reasons.size() > 6) {
            while (out.reasons.size() > 6) out.reasons.remove(out.reasons.size() - 1);
        }
        return out;
    }

    // ---------------------------------------------------- comptage de personnes

    /**
     * Estimation de personnes sans IA : détection de têtes/épaules par le contraste
     * local (gradient horizontal fort) + validation par zone. Donne un ordre de grandeur,
     * à utiliser avec le mode IA optionnel pour les classes assises.
     */
    public static Result estimatePeople(Rgb rgb, Params p) {
        Gray g = Gray.fromRgb(rgb).downscale(400);
        Gray b = ImgProc.blur3(g);
        ImgProc.OtsuResult o = ImgProc.otsu(b);
        // on cherche des taches sombres (cheveux) en haut des silhouettes
        ImgProc.Mask skin = ImgProc.threshold(b, o.threshold, true);
        skin = ImgProc.clean(skin, Math.max(2, b.w / 120));
        List<BlobAnalyzer.Blob> blobs = BlobAnalyzer.components(skin, 220, 0, 2);
        List<BlobAnalyzer.Blob> heads = new ArrayList<>();
        for (BlobAnalyzer.Blob bl : blobs) {
            double ar = bl.width() / (double) Math.max(1, bl.height());
            double fill = bl.fillRatio();
            if (ar > 0.55 && ar < 1.7 && fill > 0.35 && bl.area > 300) heads.add(bl);
        }
        Result r = new Result();
        r.count = heads.size();
        r.rawCount = heads.size();
        r.blobs.addAll(heads);
        r.reasons.add("Estimation sans IA : têtes détectées par contraste. Assis/immobiles = sous-comptage possible.");
        if (heads.size() < 2) r.confidence = Result.RED;
        else if (heads.size() < 5) r.confidence = Result.ORANGE;
        else r.confidence = Result.ORANGE;
        return r;
    }
}

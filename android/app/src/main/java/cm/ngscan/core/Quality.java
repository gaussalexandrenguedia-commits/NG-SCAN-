package cm.ngscan.core;

/**
 * Assistant de cadrage : mesure la netteté (variance du Laplacien), la luminosité,
 * le contraste et l'inclinaison d'une image. Bloque le comptage si la capture est mauvaise.
 */
public final class Quality {
    public double sharpness;      // variance du Laplacien (0..infty) — seuil mini ~18
    public double brightness;     // moyenne 0..255
    public double contrast;       // écart-type 0..128
    public double tiltDeg;        // écart à la verticale (deg) sur lignes dominantes
    public boolean tooBlurry, tooDark, tooBright, tooLowContrast, tooTilted;

    public float score01() {
        double s = 1.0;
        if (tooBlurry) s -= 0.35;
        if (tooDark || tooBright) s -= 0.25;
        if (tooLowContrast) s -= 0.15;
        if (tooTilted) s -= 0.10;
        if (s < 0) s = 0;
        return (float) s;
    }

    public boolean ok() {
        return !tooBlurry && !tooDark && !tooBright && !tooLowContrast && !tooTilted;
    }

    /** @return liste de messages de conseil (vide si tout va bien). */
    public java.util.List<String> advice() {
        java.util.List<String> a = new java.util.ArrayList<>();
        if (tooBlurry) a.add("Image floue : stabilisez le téléphone et refaites le point.");
        if (tooDark) a.add("Trop sombre : ajoutez de la lumière ou rapprochez-vous de la fenêtre.");
        if (tooBright) a.add("Trop lumineux : évitez le reflet / le contre-jour.");
        if (tooLowContrast) a.add("Contraste faible : placez les objets sur un fond uni (tissu, carton, table).");
        if (tooTilted) a.add("Cadrage incliné : gardez le téléphone parallèle au plan des objets.");
        return a;
    }

    /** Calcule les indicateurs sur une image déjà réduite (~640 px). */
    public static Quality measure(Gray g, boolean computeTilt) {
        Quality q = new Quality();
        int w = g.w, h = g.h;
        double sum = 0, sum2 = 0;
        for (byte b : g.p) {
            int v = b & 0xFF;
            sum += v;
            sum2 += v * (double) v;
        }
        double n = (double) w * h;
        q.brightness = sum / n;
        double var = sum2 / n - q.brightness * q.brightness;
        q.contrast = Math.sqrt(Math.max(0, var));

        // variance du Laplacien (noyau 4) sur l'intérieur
        double ls = 0, ls2 = 0;
        int cnt = 0;
        for (int y = 1; y < h - 1; y += 2) {
            for (int x = 1; x < w - 1; x += 2) {
                int c = g.p[y * w + x] & 0xFF;
                int lap = (g.p[(y - 1) * w + x] & 0xFF) + (g.p[(y + 1) * w + x] & 0xFF)
                        + (g.p[y * w + x - 1] & 0xFF) + (g.p[y * w + x + 1] & 0xFF) - 4 * c;
                ls += lap;
                ls2 += (double) lap * lap;
                cnt++;
            }
        }
        if (cnt > 0) {
            double m = ls / cnt;
            q.sharpness = ls2 / cnt - m * m;
        }
        if (computeTilt) {
            ImgProc.Lines l = ImgProc.detectVerticalTilt(g);
            q.tiltDeg = Math.abs(l.verticalAngleDeg);
        }

        q.tooBlurry = q.sharpness < 22;
        q.tooDark = q.brightness < 38;
        q.tooBright = q.brightness > 232;
        q.tooLowContrast = q.contrast < 13;
        q.tooTilted = q.tiltDeg > 14;
        return q;
    }
}

package cm.ngscan.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Calibration par objet de référence : l'utilisateur pose 1..5 objets identiques,
 * l'app mesure leur surface (et diamètre) et règle automatiquement les seuils
 * (surface de référence, taille minimale, rayon de morphologie).
 */
public final class Calibration {
    public static final class Measure {
        public final double area, diameter;
        public final int blobs;
        public Measure(double area, double diameter, int blobs) {
            this.area = area; this.diameter = diameter; this.blobs = blobs;
        }
    }

    /** @param rgb image de référence (déjà réduite ~640 px) ; @param count nombre d'objets posés. */
    public static Measure measure(Rgb rgb, Params base, int count) {
        Gray g = Gray.fromRgb(rgb).downscale(640);
        Gray blur = ImgProc.blur3(g);
        ImgProc.OtsuResult o = ImgProc.otsu(blur);
        ImgProc.Mask m = ImgProc.threshold(blur, o.threshold, base.darkObjects);
        double fg = m.count() / (double) (m.w * m.h);
        if (fg > 0.8) {
            ImgProc.Mask inv = new ImgProc.Mask(m.w, m.h);
            for (int i = 0; i < m.p.length; i++) inv.p[i] = (byte) (m.p[i] == 0 ? 255 : 0);
            m = inv;
        }
        m = ImgProc.clean(m, Math.max(1, base.morphRadius));
        List<BlobAnalyzer.Blob> blobs = BlobAnalyzer.components(m, 25, 0, 1);
        // garder les blobs les plus réguliers (proches du carré / du rond)
        List<BlobAnalyzer.Blob> good = new ArrayList<>();
        for (BlobAnalyzer.Blob b : blobs) {
            double ar = b.width() / (double) Math.max(1, b.height());
            if (ar < 0.4 || ar > 2.5) continue;
            if (b.fillRatio() < 0.3) continue;
            good.add(b);
        }
        if (good.isEmpty()) return new Measure(0, 0, 0);
        double totalArea = 0;
        for (BlobAnalyzer.Blob b : good) totalArea += b.area;
        int n = Math.max(1, count);
        double area = totalArea / Math.max(1, Math.min(good.size(), n));
        // si les objets sont collés en un seul blob, on divise par le nombre posé
        if (good.size() == 1 && n > 1) area = totalArea / n;
        double diam = 2 * Math.sqrt(area / Math.PI);
        return new Measure(area, diam, good.size());
    }

    /** Applique la mesure aux réglages : mini surface, morphologie et référence. */
    public static Params apply(Params base, Measure m, int count) {
        Params p = base.copy();
        if (m.area <= 0) return p;
        p.refArea = m.area;
        p.refDiameter = m.diameter;
        p.refCount = Math.max(1, count);
        p.minArea = Math.max(12, (int) Math.round(m.area * 0.33));
        // morphologie proportionnelle à la taille de l'objet
        int r = (int) Math.round(m.diameter / 26.0);
        p.morphRadius = Math.max(1, Math.min(6, r));
        p.stableVotes = 6;
        return p;
    }
}

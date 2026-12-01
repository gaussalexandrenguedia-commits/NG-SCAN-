package cm.ngscan.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Analyse d'un masque binaire : composantes connexes (4-connexité), filtres de taille,
 * et détection de blobs collés (aire anormalement grande par rapport à la médiane).
 */
public final class BlobAnalyzer {
    private BlobAnalyzer() {}

    public static final class Blob {
        public int minX, minY, maxX, maxY;
        public int area;
        public double cx, cy;
        public boolean big;          // aire >= 1.55 x médiane => probablement plusieurs objets collés
        public boolean small;        // aire < 0.34 x médiane => probablement bruit / objet partiel
        public boolean touchingEdge; // touche le bord => objet partiellement visible (douteux)

        public int width() { return maxX - minX + 1; }
        public int height() { return maxY - minY + 1; }
        public double equivalentDiameter() { return 2.0 * Math.sqrt(area / Math.PI); }
        public double fillRatio() { return area / (double) Math.max(1, width() * height()); }
    }

    /** Étiquetage 4-connexe itératif (pile explicite, pas de récursion). */
    public static List<Blob> components(ImgProc.Mask m, int minArea, int maxArea, int margin) {
        int w = m.w, h = m.h;
        int n = w * h;
        boolean[] seen = new boolean[n];
        int[] stack = new int[n];
        List<Blob> out = new ArrayList<>();
        for (int seed = 0; seed < n; seed++) {
            if (seen[seed] || m.p[seed] == 0) continue;
            seen[seed] = true;
            int sp = 0;
            stack[sp++] = seed;
            Blob b = new Blob();
            b.minX = w; b.minY = h; b.maxX = -1; b.maxY = -1;
            long sumX = 0, sumY = 0;
            int area = 0;
            while (sp > 0) {
                int idx = stack[--sp];
                int x = idx % w, y = idx / w;
                area++;
                sumX += x; sumY += y;
                if (x < b.minX) b.minX = x;
                if (x > b.maxX) b.maxX = x;
                if (y < b.minY) b.minY = y;
                if (y > b.maxY) b.maxY = y;
                if (x > 0 && !seen[idx - 1] && m.p[idx - 1] != 0) { seen[idx - 1] = true; stack[sp++] = idx - 1; }
                if (x < w - 1 && !seen[idx + 1] && m.p[idx + 1] != 0) { seen[idx + 1] = true; stack[sp++] = idx + 1; }
                if (y > 0 && !seen[idx - w] && m.p[idx - w] != 0) { seen[idx - w] = true; stack[sp++] = idx - w; }
                if (y < h - 1 && !seen[idx + w] && m.p[idx + w] != 0) { seen[idx + w] = true; stack[sp++] = idx + w; }
            }
            b.area = area;
            b.cx = sumX / (double) area;
            b.cy = sumY / (double) area;
            b.touchingEdge = b.minX <= margin || b.minY <= margin
                    || b.maxX >= w - 1 - margin || b.maxY >= h - 1 - margin;
            if (area >= minArea && (maxArea <= 0 || area <= maxArea)) out.add(b);
        }
        return out;
    }

    /** Calcule la médiane des aires et marque les blobs gros/petits. Retourne la médiane. */
    public static double flagSizeAnomalies(List<Blob> blobs) {
        if (blobs.isEmpty()) return 0;
        long[] areas = new long[blobs.size()];
        for (int i = 0; i < blobs.size(); i++) areas[i] = blobs.get(i).area;
        java.util.Arrays.sort(areas);
        double med = areas.length % 2 == 1 ? areas[areas.length / 2]
                : (areas[areas.length / 2 - 1] + areas[areas.length / 2]) / 2.0;
        for (Blob b : blobs) {
            b.big = b.area >= med * 1.55;
            b.small = b.area < med * 0.34;
        }
        return med;
    }
}

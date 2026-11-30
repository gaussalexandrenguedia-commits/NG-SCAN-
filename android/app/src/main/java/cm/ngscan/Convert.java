package cm.ngscan;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;

import cm.ngscan.core.BlobAnalyzer;
import cm.ngscan.core.ImgProc;
import cm.ngscan.core.Params;
import cm.ngscan.core.Result;
import cm.ngscan.core.Rgb;

import java.util.List;

/** Conversion des formats (YUV/NV21 -> RVB, Bitmap -> Rgb) et rendu des résultats. */
public final class Convert {
    private Convert() {}

    /** YUV_420_888 planes -> Rgb (conversion BT.601). */
    public static Rgb yuvToRgb(byte[] y, byte[] u, byte[] v, int w, int h, int maxDim) {
        int[] out = new int[w * h];
        boolean semiPlanar = u.length > 0 && v.length == 1;
        for (int yy = 0; yy < h; yy++) {
            int chromaRow = (yy >> 1) * (w >> 1);
            for (int xx = 0; xx < w; xx++) {
                int Y = y[yy * w + xx] & 0xFF;
                int ci = chromaRow + (xx >> 1);
                int U, V;
                if (semiPlanar) {
                    U = u[ci * 2] & 0xFF;
                    V = u[ci * 2 + 1] & 0xFF;
                } else {
                    U = u[Math.min(ci, u.length - 1)] & 0xFF;
                    V = v[Math.min(ci, v.length - 1)] & 0xFF;
                }
                int c = Y - 16, d = U - 128, e = V - 128;
                int r = (298 * c + 409 * e + 128) >> 8;
                int g = (298 * c - 100 * d - 208 * e + 128) >> 8;
                int b = (298 * c + 516 * d + 128) >> 8;
                out[yy * w + xx] = 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
            }
        }
        return new Rgb(w, h, out).downscale(maxDim);
    }

    /** NV21 (aperçu / capture) -> Rgb réduit. */
    public static Rgb nv21ToRgb(byte[] nv21, int w, int h, int maxDim) {
        int[] out = new int[w * h];
        int frame = w * h;
        for (int yy = 0; yy < h; yy++) {
            int chromaRow = frame + (yy >> 1) * w;
            for (int xx = 0; xx < w; xx++) {
                int Y = nv21[yy * w + xx] & 0xFF;
                int ci = chromaRow + (xx & ~1);
                int V = nv21[ci] & 0xFF;
                int U = nv21[ci + 1] & 0xFF;
                int c = Y - 16, d = U - 128, e = V - 128;
                int r = (298 * c + 409 * e + 128) >> 8;
                int g = (298 * c - 100 * d - 208 * e + 128) >> 8;
                int b = (298 * c + 516 * d + 128) >> 8;
                out[yy * w + xx] = 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
            }
        }
        return new Rgb(w, h, out).downscale(maxDim);
    }

    public static Rgb fromBitmap(Bitmap bmp, int maxDim) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        return new Rgb(w, h, px).downscale(maxDim);
    }

    public static Bitmap toBitmap(Rgb rgb) {
        Bitmap b = Bitmap.createBitmap(rgb.w, rgb.h, Bitmap.Config.ARGB_8888);
        b.setPixels(rgb.p, 0, rgb.w, 0, 0, rgb.w, rgb.h);
        return b;
    }

    /** Applique une rotation (deg = 0/90/180/270) et éventuel miroir. */
    public static Bitmap rotate(Bitmap src, int deg, boolean mirror) {
        if (deg == 0 && !mirror) return src;
        Matrix m = new Matrix();
        m.postRotate(deg);
        if (mirror) m.postScale(-1, 1);
        return Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
    }

    public static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    /** Dessine les contours des objets comptés sur l'image (preuve visuelle). */
    public static Bitmap overlay(Bitmap base, Result r, Rgb analyzed, int viewRot, boolean mirror) {
        if (r == null || r.mask == null) return base;
        Bitmap m = toBitmap(new Rgb(analyzed.w, analyzed.h, new int[analyzed.w * analyzed.h]));
        int w = analyzed.w, h = analyzed.h;
        int[] px = new int[w * h];
        ImgProc.Mask mask = r.mask;
        for (BlobAnalyzer.Blob b : r.blobs) {
            boolean warn = b.big || b.small || b.touchingEdge;
            int color = warn ? Color.rgb(255, 160, 0) : Color.rgb(0, 220, 120);
            for (int x = b.minX; x <= b.maxX; x++) {
                plot(px, w, h, x, b.minY, color, 2);
                plot(px, w, h, x, b.maxY, color, 2);
            }
            for (int y = b.minY; y <= b.maxY; y++) {
                plot(px, w, h, b.minX, y, color, 2);
                plot(px, w, h, b.maxX, y, color, 2);
            }
        }
        m.setPixels(px, 0, w, 0, 0, w, h);
        m = rotate(m, viewRot, mirror);
        return Bitmap.createScaledBitmap(m, base.getWidth(), base.getHeight(), true);
    }

    private static void plot(int[] px, int w, int h, int x, int y, int color, int r) {
        for (int dy = -r; dy <= r; dy++)
            for (int dx = -r; dx <= r; dx++) {
                int xx = x + dx, yy = y + dy;
                if (xx >= 0 && yy >= 0 && xx < w && yy < h) px[yy * w + xx] = color;
            }
    }

    /**
     * Corrige un comptage manuellement : applique les points ajoutés (+) et retirés (-)
     * en coordonnées normalisées [0,1] de l'image affichée.
     */
    public static int countWithMarks(Result r, List<float[]> added, List<float[]> removed,
                                     int viewW, int viewH) {
        int n = r == null ? 0 : r.count;
        // points ajoutés = objets visibles non détectés
        n += added.size();
        // points retirés = faux positifs : on retire le blob le plus proche
        java.util.Set<Integer> removedBlobs = new java.util.HashSet<>();
        if (r != null && removed != null) {
            for (float[] pt : removed) {
                int best = -1;
                double bestD = Double.MAX_VALUE;
                for (int i = 0; i < r.blobs.size(); i++) {
                    BlobAnalyzer.Blob b = r.blobs.get(i);
                    double bx = b.cx / Math.max(1, r.mask.w), by = b.cy / Math.max(1, r.mask.h);
                    double d = Math.hypot(pt[0] - bx, pt[1] - by);
                    if (d < bestD && !removedBlobs.contains(i)) {
                        bestD = d;
                        best = i;
                    }
                }
                if (best >= 0) removedBlobs.add(best);
            }
        }
        n -= removedBlobs.size();
        return Math.max(0, n);
    }
}

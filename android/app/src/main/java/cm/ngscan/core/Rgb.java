package cm.ngscan.core;

/**
 * Image RVB stockée en ARGB (int[]), sans dépendance Android.
 * Utilisée par la couche app pour convertir un Bitmap (getPixels) ou une image YUV.
 */
public final class Rgb {
    public final int w, h;
    public final int[] p; // ARGB

    public Rgb(int w, int h) {
        this(w, h, new int[w * h]);
    }

    public Rgb(int w, int h, int[] pixels) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("taille invalide " + w + "x" + h);
        if (pixels.length < w * h) throw new IllegalArgumentException("pixels trop courts");
        this.w = w;
        this.h = h;
        this.p = pixels;
    }

    /** Réduction par moyenne de blocs (rapide, adaptée au mobile). */
    public Rgb downscale(int maxDim) {
        int factor = Math.max(1, (int) Math.ceil(Math.max(w, h) / (double) maxDim));
        if (factor == 1) return this;
        int nw = Math.max(1, w / factor), nh = Math.max(1, h / factor);
        int[] out = new int[nw * nh];
        for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) {
                int r = 0, g = 0, b = 0, n = 0;
                for (int yy = 0; yy < factor; yy++) {
                    int sy = y * factor + yy;
                    if (sy >= h) break;
                    int row = sy * w;
                    for (int xx = 0; xx < factor; xx++) {
                        int sx = x * factor + xx;
                        if (sx >= w) break;
                        int c = p[row + sx];
                        r += (c >> 16) & 0xFF;
                        g += (c >> 8) & 0xFF;
                        b += c & 0xFF;
                        n++;
                    }
                }
                if (n == 0) n = 1;
                out[y * nw + x] = 0xFF000000 | ((r / n) << 16) | ((g / n) << 8) | (b / n);
            }
        }
        return new Rgb(nw, nh, out);
    }
}

package cm.ngscan.core;

/** Image en niveaux de gris (1 octet/pixel), sans dépendance Android. */
public final class Gray {
    public final int w, h;
    public final byte[] p;

    public Gray(int w, int h) {
        this(w, h, new byte[w * h]);
    }

    public Gray(int w, int h, byte[] data) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("taille invalide " + w + "x" + h);
        if (data.length < w * h) throw new IllegalArgumentException("buffer trop court");
        this.w = w;
        this.h = h;
        this.p = data;
    }

    public static Gray fromRgb(Rgb in) {
        Gray g = new Gray(in.w, in.h);
        int n = in.w * in.h;
        for (int i = 0; i < n; i++) {
            int c = in.p[i];
            int r = (c >> 16) & 0xFF, gr = (c >> 8) & 0xFF, b = c & 0xFF;
            g.p[i] = (byte) ((r * 299 + gr * 587 + b * 114) / 1000);
        }
        return g;
    }

    public Gray copy() {
        byte[] d = new byte[p.length];
        System.arraycopy(p, 0, d, 0, p.length);
        return new Gray(w, h, d);
    }

    public int at(int x, int y) {
        if (x < 0) x = 0;
        if (y < 0) y = 0;
        if (x >= w) x = w - 1;
        if (y >= h) y = h - 1;
        return p[y * w + x] & 0xFF;
    }

    public void set(int x, int y, int v) {
        if (x < 0 || y < 0 || x >= w || y >= h) return;
        p[y * w + x] = (byte) (v < 0 ? 0 : (v > 255 ? 255 : v));
    }

    public Gray copyCrop(int x0, int y0, int cw, int ch) {
        Gray o = new Gray(cw, ch);
        for (int y = 0; y < ch; y++) {
            int sy = y + y0;
            for (int x = 0; x < cw; x++) {
                int sx = x + x0;
                if (sx >= 0 && sy >= 0 && sx < w && sy < h) o.p[y * cw + x] = p[sy * w + sx];
            }
        }
        return o;
    }

    /** Réduction par moyenne de blocs. */
    public Gray downscale(int maxDim) {
        int factor = Math.max(1, (int) Math.ceil(Math.max(w, h) / (double) maxDim));
        if (factor == 1) return this;
        int nw = Math.max(1, w / factor), nh = Math.max(1, h / factor);
        byte[] out = new byte[nw * nh];
        for (int y = 0; y < nh; y++) {
            for (int x = 0; x < nw; x++) {
                int s = 0, n = 0;
                for (int yy = 0; yy < factor; yy++) {
                    int sy = y * factor + yy;
                    if (sy >= h) break;
                    int row = sy * w;
                    for (int xx = 0; xx < factor; xx++) {
                        int sx = x * factor + xx;
                        if (sx >= w) break;
                        s += p[row + sx] & 0xFF;
                        n++;
                    }
                }
                out[y * nw + x] = (byte) (n == 0 ? 0 : s / n);
            }
        }
        return new Gray(nw, nh, out);
    }

    public long[] histogram() {
        long[] hst = new long[256];
        for (byte b : p) hst[b & 0xFF]++;
        return hst;
    }
}

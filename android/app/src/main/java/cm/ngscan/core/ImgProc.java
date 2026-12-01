package cm.ngscan.core;

/**
 * Opérations type OpenCV en Java pur, optimisées pour mobile :
 * blur gaussien, Otsu, seuillage adaptatif, CLAHE, morphologie (rect / ellipse),
 * détection de lignes (Sobel + Hough) pour l'assistant de cadrage.
 */
public final class ImgProc {
    private ImgProc() {}

    // ---------------------------------------------------------------- Masque

    /** Masque binaire 8 bits (0 = fond, 255 = objet). */
    public static final class Mask {
        public final int w, h;
        public final byte[] p;

        public Mask(int w, int h) { this(w, h, new byte[w * h]); }

        public Mask(int w, int h, byte[] data) {
            this.w = w; this.h = h; this.p = data;
        }

        public boolean get(int x, int y) {
            if (x < 0 || y < 0 || x >= w || y >= h) return false;
            return (p[y * w + x] & 0xFF) != 0;
        }

        public void set(int x, int y, boolean v) {
            if (x < 0 || y < 0 || x >= w || y >= h) return;
            p[y * w + x] = (byte) (v ? 255 : 0);
        }

        public Mask copy() {
            byte[] d = new byte[p.length];
            System.arraycopy(p, 0, d, 0, p.length);
            return new Mask(w, h, d);
        }

        public int count() {
            int s = 0;
            for (byte b : p) if (b != 0) s++;
            return s;
        }

        public Mask eroded() { return morph(this, true, 1); }
        public Mask dilated() { return morph(this, false, 1); }
        public Mask opened() { return eroded().dilated(); }
        public Mask closed() { return dilated().eroded(); }
    }

    // -------------------------------------------------------------- Filtrage

    /** Blur gaussien 3x3 (noyau 1-2-1 séparable). */
    public static Gray blur3(Gray src) {
        int w = src.w, h = src.h;
        byte[] tmp = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int a = src.p[row + (x > 0 ? x - 1 : 0)] & 0xFF;
                int b = src.p[row + x] & 0xFF;
                int c = src.p[row + (x < w - 1 ? x + 1 : w - 1)] & 0xFF;
                tmp[row + x] = (byte) ((a + 2 * b + c + 2) >> 2);
            }
        }
        byte[] out = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int y0 = (y > 0 ? y - 1 : 0) * w, y1 = y * w, y2 = (y < h - 1 ? y + 1 : h - 1) * w;
            for (int x = 0; x < w; x++) {
                out[y1 + x] = (byte) (((tmp[y0 + x] & 0xFF) + 2 * (tmp[y1 + x] & 0xFF) + (tmp[y2 + x] & 0xFF) + 2) >> 2);
            }
        }
        return new Gray(w, h, out);
    }

    /** Blur gaussien approximé par deux passes de moyenne 3x3 (plus léger). */
    public static Gray blurFast(Gray src) {
        int w = src.w, h = src.h;
        byte[] tmp = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int a = src.p[row + (x > 0 ? x - 1 : 0)] & 0xFF;
                int b = src.p[row + (x < w - 1 ? x + 1 : w - 1)] & 0xFF;
                tmp[row + x] = (byte) ((a + (src.p[row + x] & 0xFF) + b) / 3);
            }
        }
        byte[] out = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int y0 = (y > 0 ? y - 1 : 0) * w, y1 = y * w, y2 = (y < h - 1 ? y + 1 : h - 1) * w;
            for (int x = 0; x < w; x++) {
                out[y1 + x] = (byte) (((tmp[y0 + x] & 0xFF) + (tmp[y1 + x] & 0xFF) + (tmp[y2 + x] & 0xFF)) / 3);
            }
        }
        return new Gray(w, h, out);
    }

    // ----------------------------------------------------------- Seuillages

    /** Seuil d'Otsu (0..255) et mesure de bimodalité (0..1 ; &gt;0.55 = deux populations nettes). */
    public static final class OtsuResult {
        public final int threshold;
        public final double separability; // eta = variance inter-classes / variance totale
        public final double betweenVariance; // magnitude absolue de la séparation (0 = rien)
        public OtsuResult(int t, double sep, double between) {
            threshold = t; separability = sep; betweenVariance = between;
        }
    }

    public static OtsuResult otsu(Gray g) {
        long[] hist = g.histogram();
        int total = g.w * g.h;
        double sum = 0;
        for (int i = 0; i < 256; i++) sum += i * (double) hist[i];
        double sumB = 0;
        int wB = 0;
        double maxVar = -1;
        int best = 127;
        double totalMean = sum / total;
        for (int t = 0; t < 256; t++) {
            wB += (int) hist[t];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;
            sumB += t * (double) hist[t];
            double mB = sumB / wB;
            double mF = (sum - sumB) / wF;
            double between = (double) wB * wF * (mB - mF) * (mB - mF);
            if (between > maxVar) {
                maxVar = between;
                best = t;
            }
        }
        // variance totale (pour eta)
        double varTot = 0;
        for (int i = 0; i < 256; i++) {
            double d = i - totalMean;
            varTot += hist[i] * d * d;
        }
        varTot /= total;
        double between = maxVar / ((double) total * total);
        double eta = varTot <= 1e-9 ? 0 : between / varTot;
        if (eta > 1) eta = 1;
        return new OtsuResult(best, eta, between);
    }

    /** Seuillage binaire : mask = px &lt; t ? inv : !inv (par défaut, objets sombres sur fond clair). */
    public static Mask threshold(Gray g, int t, boolean darkObjects) {
        Mask m = new Mask(g.w, g.h);
        for (int i = 0; i < m.p.length; i++) {
            int v = g.p[i] & 0xFF;
            boolean fg = darkObjects ? v < t : v > t;
            m.p[i] = (byte) (fg ? 255 : 0);
        }
        return m;
    }

    /** Seuillage adaptatif (moyenne locale - C). Robuste aux éclairages inégaux. */
    public static Mask adaptiveThreshold(Gray g, int blockSize, int c, boolean darkObjects) {
        int w = g.w, h = g.h;
        blockSize = Math.max(3, blockSize | 1);
        int half = blockSize / 2;
        // somme intégrale (long pour éviter l'overflow)
        long[] integ = new long[(w + 1) * (h + 1)];
        for (int y = 0; y < h; y++) {
            long rowSum = 0;
            for (int x = 0; x < w; x++) {
                rowSum += g.p[y * w + x] & 0xFF;
                integ[(y + 1) * (w + 1) + (x + 1)] = integ[y * (w + 1) + (x + 1)] + rowSum;
            }
        }
        Mask m = new Mask(w, h);
        for (int y = 0; y < h; y++) {
            int y0 = Math.max(0, y - half), y1 = Math.min(h - 1, y + half);
            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - half), x1 = Math.min(w - 1, x + half);
                long s = integ[(y1 + 1) * (w + 1) + (x1 + 1)] - integ[y0 * (w + 1) + (x1 + 1)]
                        - integ[(y1 + 1) * (w + 1) + x0] + integ[y0 * (w + 1) + x0];
                int n = (x1 - x0 + 1) * (y1 - y0 + 1);
                int mean = (int) (s / n);
                int v = g.p[y * w + x] & 0xFF;
                boolean fg = darkObjects ? v < mean - c : v > mean + c;
                m.p[y * w + x] = (byte) (fg ? 255 : 0);
            }
        }
        return m;
    }

    /** CLAHE simplifié (tuiles 8x8, clip 2.0) pour lumière inégale. */
    public static Gray clahe(Gray g) {
        int tiles = 8;
        int tw = Math.max(1, g.w / tiles), th = Math.max(1, g.h / tiles);
        int[][] maps = new int[tiles * tiles][];
        for (int ty = 0; ty < tiles; ty++) {
            for (int tx = 0; tx < tiles; tx++) {
                int x0 = tx * tw, y0 = ty * th;
                int x1 = Math.min(g.w, x0 + tw), y1 = Math.min(g.h, y0 + th);
                long[] hist = new long[256];
                int n = 0;
                for (int y = y0; y < y1; y++)
                    for (int x = x0; x < x1; x++) {
                        hist[g.p[y * g.w + x] & 0xFF]++;
                        n++;
                    }
                if (n == 0) n = 1;
                int clip = Math.max(1, (int) (2.0 * n / 256));
                long excess = 0;
                for (int i = 0; i < 256; i++) {
                    if (hist[i] > clip) {
                        excess += hist[i] - clip;
                        hist[i] = clip;
                    }
                }
                long add = excess / 256;
                for (int i = 0; i < 256; i++) hist[i] += add;
                int[] map = new int[256];
                long cum = 0;
                for (int i = 0; i < 256; i++) {
                    cum += hist[i];
                    map[i] = (int) (cum * 255 / n);
                }
                maps[ty * tiles + tx] = map;
            }
        }
        Gray out = new Gray(g.w, g.h);
        for (int y = 0; y < g.h; y++) {
            for (int x = 0; x < g.w; x++) {
                int v = g.p[y * g.w + x] & 0xFF;
                int fx = Math.min(tiles - 1, x / tw), fy = Math.min(tiles - 1, y / th);
                int m = maps[fy * tiles + fx][v];
                out.p[y * g.w + x] = (byte) m;
            }
        }
        return out;
    }

    // --------------------------------------------------------- Morphologie

    /** Érosion (erode=true) ou dilatation par élément structurant rectangulaire ou elliptique. */
    public static Mask morph(Mask m, boolean erode, int radius) {
        return morph(m, erode, radius, true);
    }

    /** @param ellipse true = noyau elliptique (rond), false = carré. */
    public static Mask morph(Mask m, boolean erode, int radius, boolean ellipse) {
        if (radius <= 0) return m.copy();
        int w = m.w, h = m.h;
        int r = radius;
        // construction du noyau
        int size = 2 * r + 1;
        boolean[] kernel = new boolean[size * size];
        if (ellipse) {
            double rr = r + 0.5;
            for (int y = -r; y <= r; y++)
                for (int x = -r; x <= r; x++)
                    if ((x * x + y * y) <= rr * rr) kernel[(y + r) * size + (x + r)] = true;
        } else {
            java.util.Arrays.fill(kernel, true);
        }
        // passes horizontale puis verticale pour les noyaux pleins (cas carré), sinon noyau complet
        Mask out = new Mask(w, h);
        if (!ellipse) {
            Mask tmp = new Mask(w, h);
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    boolean v = erode;
                    for (int dx = -r; dx <= r && (erode ? v : !v); dx++) {
                        int sx = x + dx;
                        boolean on = sx >= 0 && sx < w && m.p[row + sx] != 0;
                        v = erode ? (v && on) : (v || on);
                    }
                    tmp.p[row + x] = (byte) (v ? 255 : 0);
                }
            }
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    boolean v = erode;
                    for (int dy = -r; dy <= r && (erode ? v : !v); dy++) {
                        int sy = y + dy;
                        boolean on = sy >= 0 && sy < h && tmp.p[sy * w + x] != 0;
                        v = erode ? (v && on) : (v || on);
                    }
                    out.p[y * w + x] = (byte) (v ? 255 : 0);
                }
            }
        } else {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    boolean v = erode;
                    for (int ky = -r; ky <= r && (erode ? v : !v); ky++) {
                        int sy = y + ky;
                        for (int kx = -r; kx <= r; kx++) {
                            if (!kernel[(ky + r) * size + (kx + r)]) continue;
                            int sx = x + kx;
                            boolean on = sx >= 0 && sy >= 0 && sx < w && sy < h && m.p[sy * w + sx] != 0;
                            v = erode ? (v && on) : (v || on);
                            if (erode ? !v : v) break;
                        }
                    }
                    out.p[y * w + x] = (byte) (v ? 255 : 0);
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------- Lignes (Sobel/Hough)

    /** Détection de lignes dominantes : renvoie l'angle vertical (degrés) et le nombre de votes. */
    public static final class Lines {
        public final double verticalAngleDeg;
        public final int votes;
        public final int houghSize;
        public Lines(double a, int v, int hs) { verticalAngleDeg = a; votes = v; houghSize = hs; }
    }

    /** Hough standard sur image réduite à 320 px max ; angle retourné = inclinaison verticale. */
    public static Lines detectVerticalTilt(Gray src) {
        Gray g = src.downscale(320);
        int w = g.w, h = g.h;
        byte[] mag = new byte[w * h];
        int maxMag = 0;
        for (int y = 1; y < h - 1; y++) {
            for (int x = 1; x < w - 1; x++) {
                int gx = -(g.p[(y - 1) * w + x - 1] & 0xFF) + (g.p[(y - 1) * w + x + 1] & 0xFF)
                        - 2 * (g.p[y * w + x - 1] & 0xFF) + 2 * (g.p[y * w + x + 1] & 0xFF)
                        - (g.p[(y + 1) * w + x - 1] & 0xFF) + (g.p[(y + 1) * w + x + 1] & 0xFF);
                int gy = -(g.p[(y - 1) * w + x - 1] & 0xFF) - 2 * (g.p[(y - 1) * w + x] & 0xFF) - (g.p[(y - 1) * w + x + 1] & 0xFF)
                        + (g.p[(y + 1) * w + x - 1] & 0xFF) + 2 * (g.p[(y + 1) * w + x] & 0xFF) + (g.p[(y + 1) * w + x + 1] & 0xFF);
                int m = Math.abs(gx) + Math.abs(gy);
                if (m > 255) m = 255;
                mag[y * w + x] = (byte) m;
                if (m > maxMag) maxMag = m;
            }
        }
        int thr = Math.max(30, maxMag / 2);
        int thetaBins = 180;
        int diag = (int) Math.ceil(Math.sqrt(w * w + h * h));
        int rhoBins = diag + 1;
        double[] cos = new double[thetaBins], sin = new double[thetaBins];
        for (int t = 0; t < thetaBins; t++) {
            double a = Math.toRadians(t);
            cos[t] = Math.cos(a);
            sin[t] = Math.sin(a);
        }
        int[] acc = new int[thetaBins * rhoBins];
        int votes = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int m = mag[y * w + x] & 0xFF;
                if (m < thr) continue;
                for (int t = 0; t < thetaBins; t++) {
                    int r = (int) Math.round(x * cos[t] + y * sin[t]);
                    if (r < 0 || r >= rhoBins) continue;
                    acc[t * rhoBins + r]++;
                    votes++;
                }
            }
        }
        int bestT = 0, bestR = 0, bestV = 0;
        // Privilégier les lignes verticales (thêta ~0° ou ~180° en convention normale)
        for (int t = 0; t < thetaBins; t++) {
            for (int r = 0; r < rhoBins; r++) {
                int v = acc[t * rhoBins + r];
                if (v > bestV) { bestV = v; bestT = t; bestR = r; }
            }
        }
        // angle de la normale ; une ligne verticale a thêta ~ 0 ou 180
        double normal = bestT;
        double vertical = normal < 90 ? normal : normal - 180; // -90..90 : écart à la verticale
        return new Lines(vertical, bestV, rhoBins);
    }

    // ------------------------------------------------------------ Divers

    /** Normalisation min/max des niveaux (utile pour images sombres). */
    public static Gray normalize(Gray g) {
        int mn = 255, mx = 0;
        for (byte b : g.p) {
            int v = b & 0xFF;
            if (v < mn) mn = v;
            if (v > mx) mx = v;
        }
        if (mx - mn < 8) return g;
        double k = 255.0 / (mx - mn);
        Gray o = new Gray(g.w, g.h);
        for (int i = 0; i < g.p.length; i++) {
            int v = (int) Math.round(((g.p[i] & 0xFF) - mn) * k);
            o.p[i] = (byte) (v < 0 ? 0 : (v > 255 ? 255 : v));
        }
        return o;
    }

    /** Nettoyage de masque : ouverture puis fermeture de rayon r (noyau rect). */
    public static Mask clean(Mask m, int r) {
        if (r <= 0) return m.copy();
        Mask o = morph(m, true, r, false);
        o = morph(o, false, r, false);
        o = morph(o, false, r, false);
        o = morph(o, true, r, false);
        return o;
    }
}

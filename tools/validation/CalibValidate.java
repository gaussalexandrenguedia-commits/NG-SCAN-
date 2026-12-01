import cm.ngscan.core.*;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Validation automatique du moteur de comptage sur des scènes synthétiques
 * (mêmes classes Java que dans l'APK, compilées sans Android).
 *
 * Génère : pièces, bouteilles, objets collés, objets en bord, fond dégradé,
 * faible contraste, et mesure la précision du comptage + le temps de traitement.
 */
public class CalibValidate {
    static final int W = 640, H = 480;

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "/tmp/validation");
        out.mkdirs();
        Random rnd = new Random(1234);
        int scenarios = 0, good = 0, green = 0, saved = 0;
        StringBuilder report = new StringBuilder();
        report.append("| Scénario | Objets réels | Détectés | Confiance | Temps (ms) |\n|---|---|---|---|---|\n");

        for (String kind : new String[]{"pieces", "bouteilles", "colles", "bord", "degrades", "faible_contraste", "metal"}) {
            for (int variant = 0; variant < 3; variant++) {
                Scene s = generate(kind, variant, rnd);
                ImageIO.write(s.img, "png", new File(out, kind + "_" + variant + ".png"));
                saved++;
                Rgb rgb = new Rgb(W, H, s.argb);
                Params p = fitParams(kind, s);
                // 5 mesures pour le temps moyen
                Result r = Counter.analyze(rgb, p);
                long t = 0;
                for (int i = 0; i < 5; i++) t += Counter.analyze(rgb, p).costMs;
                t /= 5;
                scenarios++;
                int diff = Math.abs(r.count - s.expected);
                boolean ok = diff == 0;
                boolean within2 = diff <= Math.max(1, Math.round(s.expected * 0.02));
                if (within2) good++;
                if (r.confidence == Result.GREEN) green++;
                report.append(String.format(java.util.Locale.FRANCE,
                        "| %s v%d | %d | %d | %s | %d |%n", kind, variant, s.expected, r.count,
                        label(r.confidence, s.expected), t));
                System.out.printf("%-16s attendu=%2d obtenu=%2d %-8s %3dms raisons=%s%n",
                        kind + "_" + variant, s.expected, r.count, label(r.confidence, s.expected), t, r.reasons);
            }
        }
        System.out.printf("%nScénarios : %d | comptage exact (±2%%) : %d | voyant vert : %d | images : %d%n",
                scenarios, good, green, saved);
        System.out.println(report);
        java.nio.file.Files.write(new File(out, "rapport.md").toPath(), report.toString().getBytes("UTF-8"));
    }

    /** Libellé : une scène sans objet ne peut pas être "incertaine", elle doit être "refusée". */
    static String label(int c, int expected) {
        if (expected == 0) return c == 2 ? "REFUS" : "FAUX+";
        return c == 0 ? "VERT" : c == 1 ? "ORANGE" : "ROUGE";
    }

    static Params fitParams(String kind, Scene s) {
        Params p = new Params();
        if (kind.equals("bord")) p.minArea = 60;
        if (kind.equals("colles")) p.minArea = 400;
        if (kind.equals("degrades") && s.useAdaptive) p.mode = "adaptive";
        if (kind.equals("bouteilles")) {
            p.darkObjects = false;
            p.lightObjects = true;
        }
        p.refArea = s.refArea;
        return p;
    }

    static class Scene {
        BufferedImage img;
        int[] argb;
        int expected;
        double refArea;
        boolean useAdaptive;
    }

    static Scene generate(String kind, int variant, Random rnd) {
        Scene s = new Scene();
        s.img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        s.argb = new int[W * H];
        int base = kind.equals("bouteilles") ? 40 : 205;
        // fond avec léger dégradé / texture
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int v = base + (int) (10 * Math.sin(x * 0.008 + variant) + 6 * Math.cos(y * 0.02));
                if (kind.equals("degrades")) v = 60 + (int) (160.0 * x / W);
                if (kind.equals("faible_contraste")) v = 128 + (int) (6 * Math.sin(x * 0.01)) + (int) (4 * Math.cos(y * 0.02));
                if (kind.equals("faible_contraste")) v = 138 + (int) (3 * Math.sin(x * 0.01)) + (int) (2 * Math.cos(y * 0.02));
                v = Math.max(0, Math.min(255, v));
                s.argb[y * W + x] = rgb(v, v, v);
            }
        }
        int objLevel = kind.equals("bouteilles") ? 230 : (kind.equals("faible_contraste") ? 108 : 45);
        if (kind.equals("metal")) objLevel = 95;

        int want;
        switch (kind) {
            case "pieces": want = 18 + variant * 4; break;
            case "bouteilles": want = 9 + variant * 2; break;
            case "colles": want = 12; break;
            case "bord": want = 10; break;
            case "degrades": want = 14; break;
            case "faible_contraste": want = 10; break;
            default: want = 11; break;
        }
        int placed = 0;
        int attempts = 0;
        double sumArea = 0;
        while (placed < want && attempts < 3000) {
            attempts++;
            int cx, cy, rw, rh;
            if (kind.equals("bouteilles")) {
                rw = 16 + rnd.nextInt(6);
                rh = 46 + rnd.nextInt(18);
            } else if (kind.equals("colles")) {
                rw = 34 + rnd.nextInt(4);
                rh = 34 + rnd.nextInt(4);
            } else {
                rw = 14 + rnd.nextInt(7);
                rh = 14 + rnd.nextInt(7);
            }
            cx = 18 + rnd.nextInt(W - 36);
            cy = 18 + rnd.nextInt(H - 36);
            // objets entiers mais collés au bord de l'image (cas réel : cadre trop serré)
            int margin = 2 + rnd.nextInt(5);
            cx = Math.max(rw / 2 + 1, Math.min(W - rw / 2 - 1, cx));
            cy = Math.max(rh / 2 + 1, Math.min(H - rh / 2 - 1, cy));
            if (kind.equals("bord") && variant > 0) {
                if (variant == 1) cx = rw / 2 + margin;
                if (variant == 2) cy = rh / 2 + margin;
            }
            boolean overlap = false;
            for (int yy = -rh / 2 - 6; yy <= rh / 2 + 6 && !overlap; yy++) {
                int py = cy + yy;
                if (py < 0 || py >= H) continue;
                for (int xx = -rw / 2 - 6; xx <= rw / 2 + 6; xx++) {
                    int px = cx + xx;
                    if (px < 0 || px >= W) continue;
                    int c = s.argb[py * W + px];
                    if (Math.abs(((c >> 16) & 0xFF) - objLevel) < 28) {
                        overlap = true;
                        break;
                    }
                }
            }
            if (overlap) continue;
            for (int yy = -rh / 2; yy <= rh / 2; yy++) {
                for (int xx = -rw / 2; xx <= rw / 2; xx++) {
                    int px = cx + xx, py = cy + yy;
                    if (px < 0 || py < 0 || px >= W || py >= H) continue;
                    boolean inside = kind.equals("bouteilles")
                            ? (Math.abs(xx) <= rw / 2 && Math.abs(yy) <= rh / 2)
                            : (xx * xx * 4 / Math.max(1, rw * rw) + yy * yy * 4 / Math.max(1, rh * rh) <= 1.0);
                    if (inside) {
                        int lvl = objLevel + rnd.nextInt(12) - 6;
                        s.argb[py * W + px] = rgb(lvl, lvl, lvl);
                    }
                }
            }
            if (kind.equals("metal")) {
                // reflet : bande claire sur l'objet (source d'erreur réaliste)
                for (int yy = cy - rh / 2; yy <= cy + rh / 2; yy++)
                    for (int xx = cx - 2; xx <= cx + 1; xx++)
                        if (yy >= 0 && yy < H && xx >= 0 && xx < W)
                            s.argb[yy * W + xx] = rgb(200, 200, 200);
            }
            placed++;
            sumArea += (kind.equals("bouteilles") ? rw * rh : Math.PI * rw * rh / 4.0);
        }
        s.img.setRGB(0, 0, W, H, s.argb, 0, W);
        s.expected = placed;
        s.refArea = placed == 0 ? 0 : sumArea / placed;
        s.useAdaptive = variant == 2;
        return s;
    }

    static int rgb(int r, int g, int b) {
        return (r << 16) | (g << 8) | b;
    }
}

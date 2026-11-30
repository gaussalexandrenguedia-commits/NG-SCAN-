import cm.ngscan.core.*;
import java.util.*;

/** Tests ciblés : refus sans objet, suivi + ligne virtuelle, double comptage, vote. */
public class CoreTest {
    static int failures = 0;

    static void check(String what, boolean ok, String detail) {
        System.out.println((ok ? "  OK   " : "  ÉCHEC ") + what + (detail.isEmpty() ? "" : " — " + detail));
        if (!ok) failures++;
    }

    public static void main(String[] a) {
        // 1) fond uni, aucun objet : l'app doit refuser, pas inventer un chiffre
        int W = 640, H = 480;
        int[] px = new int[W * H];
        Random r = new Random(3);
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                int v = 200 + r.nextInt(5);
                px[y * W + x] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
        Params p = new Params();
        Result vide = Counter.analyze(new Rgb(W, H, px), p);
        check("scène vide → aucun objet annoncé", vide.count == 0, "count=" + vide.count + " conf=" + vide.confidence);
        check("scène vide → pas de voyant vert", vide.confidence != Result.GREEN, "conf=" + vide.confidence);

        // 2) suivi : 2 objets descendent et traversent la ligne (mouvement régulier)
        Tracker t = new Tracker();
        t.lineX1 = 0.1; t.lineY1 = 0.5; t.lineX2 = 0.9; t.lineY2 = 0.5;
        for (int frame = 0; frame < 30; frame++) {
            List<BlobAnalyzer.Blob> blobs = new ArrayList<>();
            for (int k = 0; k < 2; k++) {
                BlobAnalyzer.Blob b = new BlobAnalyzer.Blob();
                double cx = (0.30 + k * 0.30) * W;
                double cy = (0.20 + frame * 0.02) * H; // 0.20 -> 0.78 : franchit 0.5 vers le frame 16
                b.cx = cx;
                b.cy = cy;
                b.area = 400;
                b.minX = (int) cx - 10; b.maxX = (int) cx + 10;
                b.minY = (int) cy - 10; b.maxY = (int) cy + 10;
                blobs.add(b);
            }
            t.update(blobs, W, H);
        }
        check("2 objets franchissent la ligne", t.countIn + t.countOut == 2,
                "in=" + t.countIn + " out=" + t.countOut);
        check("pas de double comptage", t.countIn <= 2 && t.countOut <= 2, "in=" + t.countIn + " out=" + t.countOut);

        // 3) objet immobile : ne doit jamais franchir
        Tracker t2 = new Tracker();
        for (int frame = 0; frame < 20; frame++) {
            List<BlobAnalyzer.Blob> blobs = new ArrayList<>();
            BlobAnalyzer.Blob b = new BlobAnalyzer.Blob();
            b.cx = 320; b.cy = 240; b.area = 400;
            b.minX = 310; b.maxX = 330; b.minY = 230; b.maxY = 250;
            blobs.add(b);
            t2.update(blobs, W, H);
        }
        check("objet immobile → 0 franchissement", t2.countIn + t2.countOut == 0,
                "in=" + t2.countIn + " out=" + t2.countOut);

        // 4) double comptage
        DoubleCount d1 = new DoubleCount(240, 242), d2 = new DoubleCount(240, 251);
        check("écart 2/240 acceptable", d1.agree(), d1.verdict());
        check("écart 11/240 refusé", !d2.agree(), d2.verdict());
        check("valeur retenue = la plus basse", d1.retained() == 240, "" + d1.retained());

        // 5) vote : 9 images à 42 et 1 à 37 → 42 stable
        List<Result> frames = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            Result rr = new Result();
            rr.count = i == 7 ? 37 : 42;
            rr.confidence = Result.ORANGE;
            frames.add(rr);
        }
        Result voted = Counter.vote(frames, p);
        check("vote retient la valeur stable", voted.count == 42, "count=" + voted.count);

        System.out.println(failures == 0 ? "\nTous les tests passent." : "\n" + failures + " test(s) en échec.");
        if (failures > 0) System.exit(1);
    }
}

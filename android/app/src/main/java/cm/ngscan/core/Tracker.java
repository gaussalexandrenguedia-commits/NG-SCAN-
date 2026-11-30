package cm.ngscan.core;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Suivi d'objets par centroïde (association gloutonne) + comptage par ligne virtuelle
 * dans les deux sens (entrées / sorties). Aucun double comptage grâce aux identifiants.
 */
public final class Tracker {
    public static final class Track {
        public int id;
        public double x, y;
        public double px, py;     // position précédente (franchissement de ligne)
        public int age;          // nombre d'images vues
        public int missed;       // images manquées
        public boolean countedIn, countedOut;
        public double lastDx, lastDy;
        public int cooldown;     // anti-rebond autour de la ligne
        public int side;        // côté de la ligne au dernier passage (-1 / 0 / +1)

        public Track(int id, double x, double y) {
            this.id = id; this.x = x; this.y = y;
            this.px = x; this.py = y; this.age = 1;
        }
    }

    public final List<Track> tracks = new ArrayList<>();
    private int nextId = 1;
    /** Ligne virtuelle en coordonnées normalisées (0..1) de l'image analysée. */
    public double lineX1 = 0.15, lineY1 = 0.5, lineX2 = 0.85, lineY2 = 0.5;
    public int countIn, countOut;
    public int maxMissed = 3;   // frames avant suppression
    public int minAgeToCount = 2;
    public double gateN = 0.10; // distance max d'association (norm.)

    public void reset() {
        tracks.clear();
        countIn = 0;
        countOut = 0;
        nextId = 1;
    }

    public int activeCount() {
        return tracks.size();
    }

    /**
     * Met à jour le suivi avec les blobs détectés à cette image.
     * @param normW, normH dimensions de l'image analysée (pour normaliser les centroïdes)
     */
    public void update(List<BlobAnalyzer.Blob> blobs, int normW, int normH) {
        List<double[]> det = new ArrayList<>();
        for (BlobAnalyzer.Blob b : blobs) det.add(new double[]{b.cx / normW, b.cy / normH});
        boolean[] used = new boolean[det.size()];
        // association gloutonne : pour chaque piste, le blob le plus proche dans une porte
        for (Track t : tracks) {
            int best = -1;
            double bestD = gateN;
            for (int i = 0; i < det.size(); i++) {
                if (used[i]) continue;
                double[] d = det.get(i);
                double dist = Math.hypot(d[0] - t.x, d[1] - t.y);
                if (dist < bestD) { bestD = dist; best = i; }
            }
            if (best >= 0) {
                double[] d = det.get(best);
                used[best] = true;
                t.px = t.x;
                t.py = t.y;
                t.lastDx = d[0] - t.x;
                t.lastDy = d[1] - t.y;
                t.x = d[0];
                t.y = d[1];
                t.age++;
                t.missed = 0;
                if (t.cooldown > 0) t.cooldown--;
                // Franchissement de la ligne : on compare le côté signé de la position
                // précédente et de la position actuelle. Robuste quand la piste tombe
                // pile sur la ligne (côté = 0 : on attend d'être franchement d'un côté).
                double sgn = (lineX2 - lineX1) * (t.y - lineY1) - (lineY2 - lineY1) * (t.x - lineX1);
                int news = Math.abs(sgn) < 1e-4 ? 0 : (sgn > 0 ? 1 : -1);
                if (t.age >= minAgeToCount && t.cooldown == 0
                        && news != 0 && t.side != 0 && news != t.side
                        && Math.hypot(t.lastDx, t.lastDy) > 0.004) {
                    if (news > 0) countIn++; else countOut++;
                    t.cooldown = 8;
                    t.countedIn = true;
                }
                if (news != 0) t.side = news;
            } else {
                t.missed++;
            }
        }
        // nouvelles pistes
        for (int i = 0; i < det.size(); i++) {
            if (used[i]) continue;
            double[] d = det.get(i);
            tracks.add(new Track(nextId++, d[0], d[1]));
        }
        // suppression des pistes perdues
        Iterator<Track> it = tracks.iterator();
        while (it.hasNext()) {
            Track t = it.next();
            if (t.missed > maxMissed) it.remove();
        }
    }

    /** Deux segments se croisent-ils ? (utilisé pour la ligne virtuelle). */
    public static boolean segmentsCross(double ax, double ay, double bx, double by,
                                        double cx, double cy, double dx, double dy) {
        double d1 = cross(cx, cy, dx, dy, ax, ay);
        double d2 = cross(cx, cy, dx, dy, bx, by);
        double d3 = cross(ax, ay, bx, by, cx, cy);
        double d4 = cross(ax, ay, bx, by, dx, dy);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true;
        return false;
    }

    private static double cross(double ax, double ay, double bx, double by, double cx, double cy) {
        return (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
    }

    /** Total entrées + sorties pour la ligne virtuelle courante. */
    public int total() {
        return countIn + countOut;
    }
}

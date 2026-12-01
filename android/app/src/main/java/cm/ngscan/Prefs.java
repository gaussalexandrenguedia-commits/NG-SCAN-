package cm.ngscan;

import android.content.Context;
import android.content.SharedPreferences;

import cm.ngscan.core.Params;

/** Réglages persistants (partagés entre tous les écrans). */
public final class Prefs {
    private static final String FILE = "ngscan";

    private Prefs() {}

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static Params load(Context c) {
        SharedPreferences p = sp(c);
        Params r = new Params();
        r.mode = p.getString("mode", "auto");
        r.darkObjects = p.getBoolean("dark", true);
        r.lightObjects = p.getBoolean("light", false);
        r.refArea = p.getFloat("refArea", 0);
        r.refDiameter = p.getFloat("refDiameter", 0);
        r.refCount = p.getInt("refCount", 1);
        r.minArea = p.getInt("minArea", 60);
        r.morphRadius = p.getInt("morphRadius", 2);
        r.adaptBlock = p.getInt("adaptBlock", 31);
        r.adaptC = p.getInt("adaptC", 8);
        r.hueMin = p.getFloat("hueMin", 0);
        r.hueMax = p.getFloat("hueMax", 360);
        r.satMin = p.getFloat("satMin", 0.25f);
        r.valMin = p.getFloat("valMin", 0.10f);
        r.stableVotes = p.getInt("stableVotes", 6);
        r.analyzeMs = p.getInt("analyzeMs", 200);
        return r;
    }

    public static void save(Context c, Params r) {
        sp(c).edit()
                .putString("mode", r.mode)
                .putBoolean("dark", r.darkObjects)
                .putBoolean("light", r.lightObjects)
                .putFloat("refArea", (float) r.refArea)
                .putFloat("refDiameter", (float) r.refDiameter)
                .putInt("refCount", r.refCount)
                .putInt("minArea", r.minArea)
                .putInt("morphRadius", r.morphRadius)
                .putInt("adaptBlock", r.adaptBlock)
                .putInt("adaptC", r.adaptC)
                .putFloat("hueMin", r.hueMin)
                .putFloat("hueMax", r.hueMax)
                .putFloat("satMin", r.satMin)
                .putFloat("valMin", r.valMin)
                .putInt("stableVotes", r.stableVotes)
                .putInt("analyzeMs", r.analyzeMs)
                .apply();
    }

    public static void saveMorphology(Context c, int morphRadius) {
        // conservé pour compatibilité : la valeur est déjà persistée par save()
    }

    /**
     * Orientation appliquée aux photos/aperçus :
     *   0   = automatique (rotation capteur et écran, recommandé)
     *   90 / 180 / 270 = forcée, si l'aperçu est couché sur un modèle récalcitrant.
     */
    public static int getRotation(Context c) {
        return sp(c).getInt("rotation", 0);
    }

    public static void setRotation(Context c, int deg) {
        sp(c).edit().putInt("rotation", deg).apply();
    }

    public static void saveLastPerf(Context c, String s) {
        sp(c).edit().putString("last_perf", s).apply();
    }
}

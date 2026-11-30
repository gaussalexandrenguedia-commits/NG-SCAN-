package cm.ngscan.core;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Historique local (SQLite). Aucune connexion réseau. */
public final class Db extends SQLiteOpenHelper {
    public static final String FILE = "ngscan.db";
    private static final int VERSION = 1;

    public Db(Context ctx) {
        super(ctx, FILE, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE counts (" +
                "_id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "created_at TEXT NOT NULL," +
                "label TEXT," +
                "kind TEXT," +
                "count INTEGER NOT NULL," +
                "confidence INTEGER NOT NULL," +
                "reasons TEXT," +
                "lat REAL DEFAULT 0," +
                "lon REAL DEFAULT 0," +
                "address TEXT," +
                "photo TEXT," +
                "note TEXT," +
                "corrected INTEGER DEFAULT 0," +
                "cost_ms REAL DEFAULT 0" +
                ")");
        db.execSQL("CREATE TABLE zones (zone TEXT PRIMARY KEY, counted_at TEXT)");
        db.execSQL("CREATE INDEX idx_counts_date ON counts(created_at)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) { /* v1 */ }

    public long insert(Export.CountRecord r, String photoPath) {
        ContentValues v = new ContentValues();
        v.put("created_at", r.createdAt);
        v.put("label", r.label);
        v.put("kind", r.kind);
        v.put("count", r.count);
        v.put("confidence", r.confidence);
        v.put("reasons", r.reasons);
        v.put("lat", r.latitude);
        v.put("lon", r.longitude);
        v.put("address", r.address);
        v.put("photo", photoPath);
        v.put("note", r.note);
        v.put("corrected", r.corrected);
        v.put("cost_ms", r.costMs);
        long id = getWritableDatabase().insert("counts", null, v);
        r.id = id;
        return id;
    }

    public void update(Export.CountRecord r) {
        ContentValues v = new ContentValues();
        v.put("count", r.count);
        v.put("corrected", r.corrected);
        v.put("note", r.note);
        v.put("reasons", r.reasons);
        getWritableDatabase().update("counts", v, "_id=?", new String[]{String.valueOf(r.id)});
    }

    public void delete(long id) {
        getWritableDatabase().delete("counts", "_id=?", new String[]{String.valueOf(id)});
    }

    public List<Export.CountRecord> list(int limit) {
        List<Export.CountRecord> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("counts", null, null, null, null, null,
                "_id DESC", limit > 0 ? String.valueOf(limit) : null);
        while (c.moveToNext()) {
            Export.CountRecord r = new Export.CountRecord();
            r.id = c.getLong(c.getColumnIndexOrThrow("_id"));
            r.createdAt = c.getString(c.getColumnIndexOrThrow("created_at"));
            r.label = c.getString(c.getColumnIndexOrThrow("label"));
            r.kind = c.getString(c.getColumnIndexOrThrow("kind"));
            r.count = c.getInt(c.getColumnIndexOrThrow("count"));
            r.confidence = c.getInt(c.getColumnIndexOrThrow("confidence"));
            r.reasons = c.getString(c.getColumnIndexOrThrow("reasons"));
            r.latitude = c.getDouble(c.getColumnIndexOrThrow("lat"));
            r.longitude = c.getDouble(c.getColumnIndexOrThrow("lon"));
            r.address = c.getString(c.getColumnIndexOrThrow("address"));
            r.note = c.getString(c.getColumnIndexOrThrow("note"));
            r.corrected = c.getInt(c.getColumnIndexOrThrow("corrected"));
            r.costMs = c.getDouble(c.getColumnIndexOrThrow("cost_ms"));
            out.add(r);
        }
        c.close();
        return out;
    }

    /** Photo associée à un comptage (chemin interne). */
    public String photoOf(long id) {
        Cursor c = getReadableDatabase().query("counts", new String[]{"photo"}, "_id=?",
                new String[]{String.valueOf(id)}, null, null, null);
        String p = null;
        if (c.moveToFirst()) p = c.getString(0);
        c.close();
        return p;
    }

    public int countAll() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM counts", null);
        int n = 0;
        if (c.moveToFirst()) n = c.getInt(0);
        c.close();
        return n;
    }

    public int sumAll() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COALESCE(SUM(count),0) FROM counts", null);
        int n = 0;
        if (c.moveToFirst()) n = c.getInt(0);
        c.close();
        return n;
    }

    /** Comptings par rayon/produit (vue inventaire). */
    public List<String[]> byLabel() {
        List<String[]> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COALESCE(NULLIF(label,''),'Sans nom') AS l, SUM(count), COUNT(*), MAX(created_at) " +
                        "FROM counts GROUP BY l ORDER BY l", null);
        while (c.moveToNext()) out.add(new String[]{c.getString(0), String.valueOf(c.getInt(1)), String.valueOf(c.getInt(2)), c.getString(3)});
        c.close();
        return out;
    }

    // ---- zones déjà comptées (double comptage / reprise d'inventaire)
    public boolean zoneCounted(String zone) {
        Cursor c = getReadableDatabase().query("zones", new String[]{"zone"}, "zone=?", new String[]{zone}, null, null, null);
        boolean has = c.moveToFirst();
        c.close();
        return has;
    }

    public void markZone(String zone) {
        ContentValues v = new ContentValues();
        v.put("zone", zone);
        v.put("counted_at", Export.now());
        getWritableDatabase().insertWithOnConflict("zones", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void clearAll() {
        getWritableDatabase().delete("counts", null, null);
        getWritableDatabase().delete("zones", null, null);
    }
}

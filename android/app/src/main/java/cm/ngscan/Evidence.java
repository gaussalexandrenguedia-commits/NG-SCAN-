package cm.ngscan;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.media.ExifInterface;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Preuve photo horodatée + GPS : enregistre l'image sous forme de fichier JPEG avec
 * un bandeau (date, coordonnées, adresse, comptage, confiance) et injecte les métadonnées EXIF.
 * Entièrement local.
 */
public final class Evidence {
    private Evidence() {}

    public static File photosDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "photos");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Récupère la dernière position connue (sans réseau, sans permission demandée en arrière-plan). */
    public static Location lastLocation(Context ctx) {
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String p : lm.getProviders(true)) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l == null) continue;
                    if (best == null || l.getTime() > best.getTime()) best = l;
                } catch (SecurityException ignored) {
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    public static String address(Context ctx, double lat, double lon) {
        if (lat == 0 && lon == 0) return "";
        try {
            if (!Geocoder.isPresent()) return String.format(Locale.US, "%.5f, %.5f", lat, lon);
            Geocoder gc = new Geocoder(ctx, Locale.FRANCE);
            List<Address> list = gc.getFromLocation(lat, lon, 1);
            if (list != null && !list.isEmpty()) {
                Address a = list.get(0);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i <= a.getMaxAddressLineIndex(); i++) {
                    if (a.getAddressLine(i) != null) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(a.getAddressLine(i));
                    }
                }
                if (sb.length() > 0) return sb.toString();
            }
        } catch (Exception ignored) {
        }
        return String.format(Locale.US, "%.5f, %.5f", lat, lon);
    }

    /** Enregistre une photo annotée. Retourne le chemin du fichier. */
    public static String saveAnnotated(Context ctx, Bitmap bitmap, String label, int count,
                                       String confidence, double lat, double lon, String address,
                                       String note) {
        Bitmap out = annotate(ctx, bitmap, label, count, confidence, lat, lon, address, note);
        String name = "preuve_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg";
        File f = new File(photosDir(ctx), name);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            out.compress(Bitmap.CompressFormat.JPEG, 92, fos);
        } catch (Exception e) {
            return null;
        }
        try {
            ExifInterface exif = new ExifInterface(f.getAbsolutePath());
            exif.setAttribute(ExifInterface.TAG_DATETIME, new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(new Date()));
            exif.setAttribute(ExifInterface.TAG_MAKE, "NG SCAN");
            exif.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL == null ? "Android" : Build.MODEL);
            exif.setAttribute(ExifInterface.TAG_USER_COMMENT, "NGSCAN|count=" + count + "|label=" + (label == null ? "" : label));
            if (lat != 0 || lon != 0) {
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, toDms(Math.abs(lat), lat >= 0));
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, lat >= 0 ? "N" : "S");
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, toDms(Math.abs(lon), lon >= 0));
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, lon >= 0 ? "E" : "W");
            }
            exif.saveAttributes();
        } catch (Exception ignored) {
        }
        return f.getAbsolutePath();
    }

    private static String toDms(double coord, boolean positive) {
        int deg = (int) coord;
        double minF = (coord - deg) * 60;
        int min = (int) minF;
        double sec = (minF - min) * 60;
        return deg + "/1," + min + "/1," + Math.round(sec * 10000) + "/10000";
    }

    /** Dessine un bandeau de preuve en bas de l'image (date, GPS, produit, comptage). */
    public static Bitmap annotate(Context ctx, Bitmap src, String label, int count, String confidence,
                                  double lat, double lon, String address, String note) {
        Bitmap bmp = src;
        int maxW = 1600;
        if (bmp.getWidth() > maxW) {
            float k = maxW / (float) bmp.getWidth();
            bmp = Bitmap.createScaledBitmap(bmp, maxW, Math.max(1, (int) (bmp.getHeight() * k)), true);
        }
        Bitmap result = bmp.copy(Bitmap.Config.ARGB_8888, true);
        if (result == null) result = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(result);
        int h = result.getHeight(), w = result.getWidth();
        int bandH = Math.max(120, (int) (h * 0.16f));
        Paint bg = new Paint();
        bg.setColor(Color.argb(200, 0, 0, 0));
        c.drawRect(0, h - bandH, w, h, bg);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextSize(Math.max(22, bandH / 4.2f));
        String title = (label == null || label.isEmpty() ? "Comptage" : label) + " : " + count + " objet(s)";
        c.drawText(title, 22, h - bandH + p.getTextSize() + 12, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(Math.max(16, bandH / 6.5f));
        p.setColor(confidence != null && confidence.contains("vert") ? Color.rgb(120, 255, 150) : Color.rgb(255, 214, 120));
        c.drawText("Confiance : " + confidence, 22, h - bandH + 2.0f * p.getTextSize() + 22, p);
        p.setColor(Color.WHITE);
        String when = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRANCE).format(new Date());
        String gps = (lat == 0 && lon == 0) ? "GPS indisponible"
                : String.format(Locale.US, "%.5f, %.5f", lat, lon) + (address == null || address.isEmpty() ? "" : " — " + address);
        c.drawText(when, 22, h - bandH + 3.6f * p.getTextSize() + 26, p);
        c.drawText(gps, 22, h - bandH + 4.8f * p.getTextSize() + 28, p);
        if (note != null && !note.isEmpty()) {
            c.drawText(note.length() > 70 ? note.substring(0, 70) : note, 22, h - bandH + 6.0f * p.getTextSize() + 30, p);
        }
        p.setColor(Color.rgb(255, 255, 255));
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTextSize(Math.max(14, bandH / 8f));
        c.drawText("NG SCAN · hors-ligne", w - 22, h - bandH + p.getTextSize() + 10, p);
        return result;
    }

    /** Charge un bitmap depuis une URI de galerie, réduit à maxDim. */
    public static Bitmap decodeFromUri(Context ctx, android.net.Uri uri, int maxDim) throws java.io.IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        java.io.InputStream in = ctx.getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, o);
        if (in != null) in.close();
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / s > maxDim) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        java.io.InputStream in2 = ctx.getContentResolver().openInputStream(uri);
        Bitmap b = BitmapFactory.decodeStream(in2, null, o2);
        if (in2 != null) in2.close();
        return b;
    }

    /** Charge un bitmap en respectant la mémoire (échantillonnage). */
    public static Bitmap decode(String path, int maxDim) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / s > maxDim) s *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = s;
        Bitmap b = BitmapFactory.decodeFile(path, o2);
        return b;
    }
}

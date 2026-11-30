package cm.ngscan;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.location.Location;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ToggleButton;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import cm.ngscan.core.BlobAnalyzer;
import cm.ngscan.core.Counter;
import cm.ngscan.core.Db;
import cm.ngscan.core.Export;
import cm.ngscan.core.Params;
import cm.ngscan.core.Result;
import cm.ngscan.core.Rgb;
import cm.ngscan.core.Tracker;

/**
 * Comptage vidéo temps réel : soustraction de fond (moyenne glissante), seuillage,
 * suivi par centroïdes, ligne virtuelle entrées / sorties et vote sur 10 images.
 */
public class VideoActivity extends Activity implements Cam.FrameListener {
    private Cam cam;
    private TextureView preview;
    private LineView line;
    private Tracker tracker = new Tracker();
    private Params params;
    private TexturedCounter overlay;

    private TextView liveText, lineText, confText, reasonText;
    private ToggleButton bgToggle;
    private final List<Result> window = new ArrayList<>();
    private long lastAnalyze;
    private long fpsWindowStart;
    private int framesSeen, framesAnalyzed;
    private double fps;
    private boolean running = true;

    /** Image de fond (moyenne glissante) et masque précédent pour la stabilité. */
    private int[] bg;
    private int bgW, bgH;
    private byte[] prevMask;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        params = Prefs.load(this);
        setContentView(build());
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        preview = new TextureView(this);
        root.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlay = new TexturedCounter(this);
        root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        line = new LineView(this);
        line.setListener((x1, y1, x2, y2) -> {
            tracker.lineX1 = x1; tracker.lineY1 = y1; tracker.lineX2 = x2; tracker.lineY2 = y2;
            updateLineText();
        });
        line.setLine((float) tracker.lineX1, (float) tracker.lineY1, (float) tracker.lineX2, (float) tracker.lineY2);
        root.addView(line, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // HUD haut
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(Theme.dp(this, 14), Theme.dp(this, 40), Theme.dp(this, 14), Theme.dp(this, 8));
        LinearLayout first = new LinearLayout(this);
        first.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Theme.text(this, "←", 24, Color.WHITE, true);
        back.setOnClickListener(v -> finish());
        first.addView(back);
        liveText = Theme.text(this, "0 objet", 30, Color.WHITE, true);
        first.addView(liveText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        fps = 0;
        confText = Theme.text(this, "", 12, Theme.MUTED, false);
        first.addView(confText);
        top.addView(first);
        lineText = Theme.text(this, "", 14, Color.rgb(255, 230, 0), true);
        top.addView(lineText);
        reasonText = Theme.text(this, "Déplacez la ligne pour compter les entrées/sorties.", 11, Color.WHITE, false);
        top.addView(reasonText);
        root.addView(top);

        // Barre du bas
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(Color.argb(190, 10, 14, 20));
        bottom.setPadding(Theme.dp(this, 12), Theme.dp(this, 8), Theme.dp(this, 12), Theme.dp(this, 14));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        bgToggle = new ToggleButton(this);
        bgToggle.setTextOn("Fond à réapprendre");
        bgToggle.setTextOff("Réapprendre le fond");
        bgToggle.setChecked(false);
        bgToggle.setTextColor(Color.WHITE);
        bgToggle.setTextSize(12);
        bgToggle.setOnCheckedChangeListener((v, checked) -> {
            if (checked) resetBackground();
        });
        row.addView(bgToggle);
        TextView stop = Theme.text(this, "■ Arrêter & enregistrer", 13, Theme.ORANGE, true);
        stop.setPadding(Theme.dp(this, 14), Theme.dp(this, 6), Theme.dp(this, 6), Theme.dp(this, 6));
        stop.setOnClickListener(v -> finishAndSave());
        row.addView(stop, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bottom.addView(row);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        root.addView(bottom, blp);
        return root;
    }

    private void resetBackground() {
        bg = null;
        prevMask = null;
        tracker.reset();
        window.clear();
        reasonText.setText("Fond réappris. Gardez la caméra stable une seconde (aucun objet mobile).");
    }

    private void warmUpBackground() {
        if (bgToggle.isChecked()) bgToggle.setChecked(false);
        reasonText.setText("Apprentissage du fond… gardez le cadre vide d'objets mobiles.");
    }

    @Override
    protected void onResume() {
        super.onResume();
        running = true;
        cam = new Cam(this, preview);
        cam.setListener(this);
        cam.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        running = false;
        if (cam != null) {
            cam.close();
            cam = null;
        }
    }

    // ------------------------------------------------------------ traitement

    @Override
    public void onFrame(byte[] y, byte[] u, byte[] v, int w, int h, int rotationDeg) {
        try {
            if (!running) return;
            long now = SystemClock.elapsedRealtime();
            framesSeen++;
            if (now - lastAnalyze < Math.max(80, params.analyzeMs)) {
                cam.release();
                return;
            }
            lastAnalyze = now;
            framesAnalyzed++;
            if (now - fpsWindowStart > 1000) {
                fps = framesAnalyzed * 1000.0 / Math.max(1, now - fpsWindowStart);
                fpsWindowStart = now;
                framesAnalyzed = 0;
            }
            Rgb rgb = Convert.yuvToRgb(y, u, v, w, h, 480);
            if (bg == null || bg.length != rgb.p.length) {
                bg = new int[rgb.p.length];
                System.arraycopy(rgb.p, 0, bg, 0, bg.length);
                bgW = rgb.w;
                bgH = rgb.h;
                Ui.ui(this::warmUpBackground);
                cam.release();
                return;
            }
            List<BlobAnalyzer.Blob> blobs = detectForeground(rgb);
            tracker.update(blobs, rgb.w, rgb.h);
            cam.release();

            // vote glissant sur 10 images (comptage de présence)
            Result frame = new Result();
            frame.count = tracker.activeCount();
            frame.confidence = frame.count >= 3 ? Result.GREEN : (frame.count > 0 ? Result.ORANGE : Result.RED);
            frame.blobs.addAll(blobs);
            frame.mask = new cm.ngscan.core.ImgProc.Mask(rgb.w, rgb.h);
            window.add(frame);
            while (window.size() > 10) window.remove(0);
            final Result voted = Counter.vote(window, params);
            final int active = tracker.activeCount();
            final int in = tracker.countIn, out = tracker.countOut;
            final double f = fps;
            final List<BlobAnalyzer.Blob> bl = new ArrayList<>(blobs);
            final int rw = rgb.w, rh = rgb.h;
            Ui.ui(() -> {
                liveText.setText(active + (active == 1 ? " présent" : " présents"));
                confText.setText(String.format(java.util.Locale.FRANCE, "%.1f img/s · %d px", f, Math.max(rw, rh)));
                updateLineText();
                overlay.setBlobs(bl, rw, rh, rotationDeg, preview.getWidth(), preview.getHeight());
                if (!window.isEmpty()) {
                    reasonText.setText(voted.reasons.isEmpty() ? "" : voted.reasons.get(0));
                }
            });
        } catch (Throwable t) {
            cam.release();
        }
    }

    private void updateLineText() {
        lineText.setText("Franchissements — entrées : " + tracker.countIn + "   sorties : " + tracker.countOut
                + "\nPrésents dans le cadre : " + tracker.activeCount());
    }

    /**
     * Soustraction de fond + seuillage sur l'écart, morphologie, composantes.
     * Le fond est mis à jour lentement (0.02) pour ignorer les objets arrêtés.
     */
    private List<BlobAnalyzer.Blob> detectForeground(Rgb rgb) {
        int n = rgb.p.length;
        cm.ngscan.core.ImgProc.Mask mask = new cm.ngscan.core.ImgProc.Mask(rgb.w, rgb.h);
        int thr = 34;
        for (int i = 0; i < n; i++) {
            int c = rgb.p[i], b = bg[i];
            int dr = Math.abs(((c >> 16) & 0xFF) - ((b >> 16) & 0xFF));
            int dg = Math.abs(((c >> 8) & 0xFF) - ((b >> 8) & 0xFF));
            int db = Math.abs((c & 0xFF) - (b & 0xFF));
            int d = (dr + dg + db) / 3;
            boolean fg = d > thr;
            mask.p[i] = (byte) (fg ? 255 : 0);
            // mise à jour du fond
            int br = (b >> 16) & 0xFF, bgc = (b >> 8) & 0xFF, bb = b & 0xFF;
            int nr = br + ((((c >> 16) & 0xFF) - br) >> 5);
            int ng = bgc + ((((c >> 8) & 0xFF) - bgc) >> 5);
            int nb = bb + (((c & 0xFF) - bb) >> 5);
            bg[i] = 0xFF000000 | (nr << 16) | (ng << 8) | nb;
        }
        // stabilité temporelle : garder les pixels allumés 2 images de suite
        if (prevMask != null && prevMask.length == mask.p.length) {
            for (int i = 0; i < mask.p.length; i++) {
                if (mask.p[i] != 0 && prevMask[i] == 0) mask.p[i] = 0;
            }
        }
        prevMask = mask.p.clone();
        mask = cm.ngscan.core.ImgProc.clean(mask, Math.max(1, rgb.w / 240));
        return BlobAnalyzer.components(mask, Math.max(180, (rgb.w * rgb.h) / 900), 0, 2);
    }

    private void finishAndSave() {
        cam.release();
        Db db = new Db(this);
        Export.CountRecord r = new Export.CountRecord();
        r.createdAt = Export.now();
        r.label = "Passage vidéo";
        r.kind = "video";
        r.count = Math.max(tracker.countIn, tracker.countOut);
        r.confidence = Result.GREEN;
        r.reasons = "Entrées " + tracker.countIn + " / sorties " + tracker.countOut
                + " · présence max " + tracker.activeCount();
        Location loc = Evidence.lastLocation(this);
        if (loc != null) {
            r.latitude = loc.getLatitude();
            r.longitude = loc.getLongitude();
        }
        db.insert(r, null);
        Ui.toast(this, "Enregistré : entrées " + tracker.countIn + ", sorties " + tracker.countOut + ".");
        finish();
    }
}

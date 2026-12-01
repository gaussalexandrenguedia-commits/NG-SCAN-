package cm.ngscan;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.location.Location;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import cm.ngscan.core.Counter;
import cm.ngscan.core.Db;
import cm.ngscan.core.Export;
import cm.ngscan.core.Params;
import cm.ngscan.core.Quality;
import cm.ngscan.core.Result;
import cm.ngscan.core.Rgb;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Comptage sur photo : cadrage assisté, comptage, correction manuelle, preuve GPS. */
public class PhotoActivity extends Activity {
    private static final int REQ_PICK = 90;
    private Params params;
    private Db db;
    private Rgb current;
    private Result lastResult;
    private String currentPath;
    private Bitmap currentBitmap;
    private int rotation;
    private int shownW, shownH;    // taille d'affichage de l'image

    private FrameLayout stage;
    private ImageView image;
    private PhotoView photoView;
    private TextView countText, confText, hintText;
    private LinearLayout reasonsBox;
    private EditText label, note;
    private ProgressBar progress;
    private LinearLayout qualityRow;
    private android.view.TextureView preview;
    private Cam cam;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = new Db(this);
        params = Prefs.load(this);
        rotation = Prefs.getRotation(this); // 0 = auto, sinon valeur forcée
        setContentView(build());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentBitmap == null && image.getVisibility() != View.VISIBLE && CamSupport.hasPermission(this)) {
            preview.setVisibility(View.VISIBLE);
            image.setVisibility(View.GONE);
            cam = new Cam(this, preview);
            cam.start();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (cam != null) {
            cam.close();
            cam = null;
        }
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);

        LinearLayout topBar = Ui.topBar(this, "Comptage photo", "Galerie", v -> pickGallery());
        topBar.setOnLongClickListener(v -> {
            chooseOrientation();
            return true;
        });
        root.addView(topBar);

        stage = new FrameLayout(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        stage.setLayoutParams(slp);
        stage.setBackgroundColor(android.graphics.Color.BLACK);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setVisibility(View.GONE); // l'aperçu caméra est affiché par défaut
        stage.addView(image, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preview = new android.view.TextureView(this);
        preview.setVisibility(View.GONE);
        stage.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        photoView = new PhotoView(this);
        photoView.setListener((added, removed) -> refreshCountLine());
        stage.addView(photoView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        progress = new ProgressBar(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(Theme.dp(this, 52), Theme.dp(this, 52));
        plp.gravity = Gravity.CENTER;
        progress.setVisibility(View.GONE);
        stage.addView(progress, plp);
        hintText = Theme.text(this, "Appuyez sur « Capturer » : l'app vérifie d'abord la netteté, la lumière et l'inclinaison.",
                13, Theme.TEXT, false);
        hintText.setGravity(Gravity.CENTER);
        hintText.setBackgroundColor(android.graphics.Color.argb(150, 0, 0, 0));
        hintText.setPadding(Theme.dp(this, 12), Theme.dp(this, 8), Theme.dp(this, 12), Theme.dp(this, 8));
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.gravity = Gravity.BOTTOM;
        stage.addView(hintText, hlp);
        root.addView(stage);

        // Barre de résultat
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(Theme.CARD);
        bar.setPadding(Theme.dp(this, 12), Theme.dp(this, 8), Theme.dp(this, 12), Theme.dp(this, 4));
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        countText = Theme.text(this, "—", 26, Theme.TEXT, true);
        line.addView(countText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        confText = Theme.text(this, "", 12, Theme.MUTED, false);
        confText.setGravity(Gravity.END);
        line.addView(confText);
        bar.addView(line);
        qualityRow = new LinearLayout(this);
        qualityRow.setOrientation(LinearLayout.VERTICAL);
        bar.addView(qualityRow);
        reasonsBox = new LinearLayout(this);
        reasonsBox.setOrientation(LinearLayout.VERTICAL);
        bar.addView(reasonsBox);
        root.addView(bar);

        // Saisie du libellé
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.HORIZONTAL);
        form.setPadding(Theme.dp(this, 12), Theme.dp(this, 4), Theme.dp(this, 12), 0);
        label = Theme.input(this, "Produit / rayon (ex : boulons 8mm)", "", android.text.InputType.TYPE_CLASS_TEXT);
        form.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        note = Theme.input(this, "Note", "", android.text.InputType.TYPE_CLASS_TEXT);
        form.addView(note, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(form);

        // Boutons
        LinearLayout b1 = new LinearLayout(this);
        b1.setPadding(Theme.dp(this, 10), Theme.dp(this, 6), Theme.dp(this, 10), 0);
        Button cap = Theme.button(this, "Capturer", Theme.ACCENT);
        cap.setOnClickListener(v -> capture());
        b1.addView(cap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button add = Theme.button(this, "＋ Ajouter", Theme.CARD2);
        add.setOnClickListener(v -> { photoView.setMode(0); Ui.toast(this, "Mode ajout : appuyez sur les objets manqués."); });
        b1.addView(add, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button rem = Theme.button(this, "− Retirer", Theme.CARD2);
        rem.setOnClickListener(v -> { photoView.setMode(1); Ui.toast(this, "Mode retrait : appuyez sur un faux positif."); });
        b1.addView(rem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(b1);

        LinearLayout b2 = new LinearLayout(this);
        b2.setPadding(Theme.dp(this, 10), Theme.dp(this, 4), Theme.dp(this, 10), Theme.dp(this, 10));
        Button undo = Theme.button(this, "↶ Annuler", Theme.CARD2);
        undo.setOnClickListener(v -> photoView.undo());
        b2.addView(undo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button again = Theme.button(this, "↻ Reprendre", Theme.CARD2);
        again.setOnClickListener(v -> startOver());
        b2.addView(again, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button save = Theme.button(this, "✓ Enregistrer", Theme.BLUE);
        save.setOnClickListener(v -> saveResult());
        b2.addView(save, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(b2);
        return root;
    }

    /** Réglage d'orientation : auto (recommandé) ou forcé, si l'image apparaît couchée. */
    private void chooseOrientation() {
        final String[] labels = {"Automatique (recommandé)", "Forcer 90°", "Forcer 180°", "Forcer 270°"};
        final int[] values = {0, 90, 180, 270};
        new android.app.AlertDialog.Builder(this)
                .setTitle("Orientation de la caméra")
                .setItems(labels, (d, which) -> {
                    Prefs.setRotation(this, values[which]);
                    rotation = values[which];
                    Ui.toast(this, "Orientation : " + labels[which]);
                    startOver();
                })
                .show();
    }

    /** Repart sur l'aperçu caméra (conserve les réglages, efface la photo et les corrections). */
    private void startOver() {
        currentBitmap = null;
        currentPath = null;
        lastResult = null;
        photoView.clearMarks();
        photoView.setBoxes(new ArrayList<>(), new ArrayList<>());
        image.setVisibility(View.GONE);
        image.setImageDrawable(null);
        countText.setText("—");
        countText.setTextColor(Theme.TEXT);
        confText.setText("");
        reasonsBox.removeAllViews();
        qualityRow.removeAllViews();
        hintText.setText("Cadrez, puis « Capturer ».");
        if (CamSupport.hasPermission(this)) {
            preview.setVisibility(View.VISIBLE);
            cam = new Cam(this, preview);
            cam.start();
        } else {
            Ui.toast(this, "Autorisez la caméra pour reprendre une photo.");
        }
    }

    // ------------------------------------------------------------- capture

    private void capture() {
        if (!CamSupport.hasPermission(this)) {
            Ui.toast(this, "Autorisez la caméra pour compter.");
            return;
        }
        captureFromCamera();
    }

    private void captureFromCamera() {
        // rotation d'affichage à appliquer AVANT de libérer l'aperçu
        final int screenRot = rotation == 0 && cam != null ? cam.displayRotation() : rotation;
        // libère l'aperçu : un seul client caméra à la fois
        if (cam != null) {
            cam.close();
            cam = null;
        }
        progress.setVisibility(View.VISIBLE);
        hintText.setText("Mise au point…");
        final CamSupport cs = new CamSupport(this);
        cs.capture(screenRot, (path, bmp, rot) -> {
            cs.close();
            progress.setVisibility(View.GONE);
            if (path == null) {
                hintText.setText("Capture impossible. Vérifiez l'autorisation caméra puis réessayez.");
                startOver();
                return;
            }
            currentPath = path;
            currentBitmap = bmp;
            analyzeBitmap(bmp, rot, true);
        });
    }

    private void pickGallery() {
        Intent i = new Intent(Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                Bitmap bmp = Evidence.decodeFromUri(this, data.getData(), 1600);
                if (bmp == null) { Ui.toast(this, "Image illisible."); return; }
                File f = new File(Evidence.photosDir(this), "galerie_" + System.currentTimeMillis() + ".jpg");
                FileOutputStream fos = new FileOutputStream(f);
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                fos.close();
                currentPath = f.getAbsolutePath();
                currentBitmap = bmp;
                analyzeBitmap(bmp, 0, false);
            } catch (Exception e) {
                Ui.error(this, "Galerie", e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------- analyse

    private void analyzeBitmap(Bitmap bmp, int rot, boolean checkQuality) {
        final Bitmap rotated = rot == 0 ? bmp : Convert.rotate(bmp, rot, false);
        currentBitmap = rotated;
        if (cam != null) { cam.close(); cam = null; }
        preview.setVisibility(View.GONE);
        image.setVisibility(View.VISIBLE);
        image.setImageBitmap(rotated);
        photoView.clearMarks();
        progress.setVisibility(View.VISIBLE);
        countText.setText("…");
        confText.setText("");
        reasonsBox.removeAllViews();
        qualityRow.removeAllViews();
        final Params p = params.copy();
        Ui.bg(() -> {
            Rgb rgb = Convert.fromBitmap(rotated, 640);
            Quality q = Quality.measure(cm.ngscan.core.Gray.fromRgb(rgb), true);
            boolean blocked = checkQuality && !q.ok();
            Result r = blocked ? null : Counter.analyze(rgb, p);
            Ui.ui(() -> {
                progress.setVisibility(View.GONE);
                current = rgb;
                showQuality(q, blocked);
                if (blocked) {
                    countText.setText("Capture refusée");
                    confText.setText("");
                    hintText.setText("Reprenez la photo : " + (q.advice().isEmpty() ? "conditions insuffisantes" : q.advice().get(0)));
                    lastResult = null;
                    photoView.setBoxes(new ArrayList<>(), new ArrayList<>());
                } else {
                    lastResult = r;
                    showResult(r);
                    Prefs.saveLastPerf(this, r.costMs + " ms pour " + rgb.w + "×" + rgb.h + " px");
                }
                computeImageRect();
            });
        });
    }

    private void showQuality(Quality q, boolean blocked) {
        qualityRow.removeAllViews();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Theme.text(this, q.ok() ? "✓ Cadrage correct"
                        : "⚠ " + (blocked ? "Capture insuffisante" : "Cadrage à améliorer"),
                12, q.ok() ? Theme.GREEN : Theme.ORANGE, true);
        row.addView(t);
        TextView m = Theme.text(this, String.format(java.util.Locale.FRANCE,
                "  netteté %d · lumière %d · contraste %d · inclinaison %.0f°",
                (int) q.sharpness, (int) q.brightness, (int) q.contrast, q.tiltDeg), 11, Theme.MUTED, false);
        row.addView(m);
        qualityRow.addView(row);
        if (!q.ok()) {
            for (String a : q.advice()) {
                TextView adv = Theme.text(this, "• " + a, 12, Theme.ORANGE, false);
                qualityRow.addView(adv);
            }
        }
    }

    private void showResult(Result r) {
        hintText.setText("Vert = détecté · Orange = douteux · ＋ ajouter / − retirer au doigt.");
        refreshCountLine();
        confText.setText(Ui.badgeText(this, r.confidence));
        confText.setTextColor(Ui.colorFor(r.confidence));
        reasonsBox.removeAllViews();
        for (String reason : r.reasons) {
            reasonsBox.addView(Theme.text(this, "• " + reason, 11, Theme.MUTED, false));
        }
        // boîtes
        List<RectF> boxes = new ArrayList<>();
        List<Boolean> warn = new ArrayList<>();
        int W = Math.max(1, r.mask.w), H = Math.max(1, r.mask.h);
        for (cm.ngscan.core.BlobAnalyzer.Blob bl : r.blobs) {
            boxes.add(new RectF(bl.minX, bl.minY, bl.maxX, bl.maxY));
            warn.add(bl.big || bl.small || bl.touchingEdge);
        }
        photoView.setBoxes(boxes, warn, W, H);
    }

    private void computeImageRect() {
        if (currentBitmap == null) return;
        int vw = stage.getWidth(), vh = stage.getHeight();
        if (vw == 0 || vh == 0) return;
        float bw = currentBitmap.getWidth(), bh = currentBitmap.getHeight();
        float k = Math.min(vw / bw, vh / bh);
        shownW = (int) (bw * k);
        shownH = (int) (bh * k);
        int ox = (vw - shownW) / 2, oy = (vh - shownH) / 2;
        photoView.setImageRect(new RectF(ox, oy, ox + shownW, oy + shownH));
    }

    private void refreshCountLine() {
        if (lastResult == null) return;
        int n = Convert.countWithMarks(lastResult, photoView.addedNorm(), photoView.removedNorm(), shownW, shownH);
        String extra = "";
        if (photoView.addedCount() > 0 || photoView.removedCount() > 0) {
            extra = "  (base " + lastResult.count + " · +" + photoView.addedCount() + " / −" + photoView.removedCount() + ")";
        }
        String value = lastResult.confidence == Result.RED
                ? (n > 0 ? "Incertain (~" + n + ")" : "Incertain")
                : (n + (n == 1 ? " objet" : " objets"));
        countText.setText(value + extra);
        countText.setTextColor(lastResult.confidence == Result.RED ? Theme.ORANGE : Theme.TEXT);
    }

    // ------------------------------------------------------------ enregistrer

    private void saveResult() {
        if (lastResult == null) {
            Ui.toast(this, "Faites d'abord un comptage.");
            return;
        }
        final int corrected = Convert.countWithMarks(lastResult, photoView.addedNorm(),
                photoView.removedNorm(), shownW, shownH);
        final int marks = photoView.addedCount() + photoView.removedCount();
        String lbl = label.getText().toString().trim();
        if (lbl.isEmpty()) lbl = "Comptage";
        final String finalLabel = lbl;
        final String finalNote = note.getText().toString().trim();
        final Result result = lastResult;
        final Bitmap bmp = currentBitmap;
        final String reasons = joinReasons(result);
        Ui.toast(this, "Enregistrement…");
        Ui.bg(() -> {
            Location loc = Evidence.lastLocation(this);
            double lat = loc == null ? 0 : loc.getLatitude();
            double lon = loc == null ? 0 : loc.getLongitude();
            String addr = Evidence.address(this, lat, lon);
            Export.CountRecord r = new Export.CountRecord();
            r.createdAt = Export.now();
            r.label = finalLabel;
            r.kind = "photo";
            r.count = corrected;
            r.confidence = result.confidence;
            r.reasons = reasons;
            r.latitude = lat;
            r.longitude = lon;
            r.address = addr;
            r.note = finalNote;
            r.corrected = marks > 0 ? 1 : 0;
            r.costMs = result.costMs;
            String proofPath = null;
            if (bmp != null) {
                Bitmap proof = Evidence.annotate(this, bmp, finalLabel, corrected,
                        Export.confidenceLabel(result.confidence), lat, lon, addr, finalNote);
                try {
                    File f = new File(Evidence.photosDir(this), "preuve_" + Ui.stamp() + "_" + System.currentTimeMillis() + ".jpg");
                    FileOutputStream fos = new FileOutputStream(f);
                    proof.compress(Bitmap.CompressFormat.JPEG, 90, fos);
                    fos.close();
                    proofPath = f.getAbsolutePath();
                } catch (Exception ignored) {
                }
            }
            db.insert(r, proofPath);
            final String where = (addr == null || addr.isEmpty()) ? "" : "\nPreuve GPS : " + addr;
            Ui.ui(() -> {
                Ui.toast(this, "Enregistré : " + corrected + " objets." + where);
                finish();
            });
        });
    }

    private String joinReasons(Result r) {
        StringBuilder sb = new StringBuilder();
        for (String s : r.reasons) {
            if (sb.length() > 0) sb.append(" | ");
            sb.append(s);
        }
        return sb.toString();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        computeImageRect();
    }
}

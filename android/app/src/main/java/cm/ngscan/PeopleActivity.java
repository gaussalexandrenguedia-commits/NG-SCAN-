package cm.ngscan;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.location.Location;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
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

/**
 * Comptage de personnes sans IA : estimation par contraste (têtes), avec avertissement
 * explicite sur les limites (personnes assises, immobiles, dos tournés) et solution
 * de repli par zones / ligne virtuelle (mode vidéo).
 */
public class PeopleActivity extends Activity {
    private Db db;
    private Params params;
    private Result last;
    private Bitmap photo;
    private ProgressBar progress;
    private ImageView image;
    private TextView resultText, detailText;
    private EditText zone;
    private Button retake;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = new Db(this);
        params = Prefs.load(this);
        setContentView(build());
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);
        root.addView(Ui.topBar(this, "Personnes (sans IA)", "Vidéo", v -> {
            startActivity(new android.content.Intent(this, VideoActivity.class));
        }));

        LinearLayout warn = Theme.card(this);
        warn.addView(Theme.text(this, "⚠ Ce mode est un ordre de grandeur", 14, Theme.ORANGE, true));
        TextView wt = Theme.text(this,
                "La vision classique compte les têtes sombres par contraste. Elle est faible quand les personnes " +
                        "sont assises et immobiles, dos tournés, ou avec chapeau. " +
                        "Pour une salle de classe : comptez par rangées (une photo par rangée) ou utilisez la vidéo " +
                        "avec ligne virtuelle à l'entrée. Le comptage n'est jamais présenté comme exact : " +
                        "voyant orange par défaut.", 12, Theme.MUTED, false);
        wt.setLineSpacing(0, 1.2f);
        warn.addView(wt);
        root.addView(warn);

        LinearLayout stage = Theme.card(this);
        stage.setPadding(0, 0, 0, 0);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setMinimumHeight(Theme.dp(this, 220));
        stage.addView(image, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 260)));
        progress = new ProgressBar(this);
        stage.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(stage);

        resultText = Theme.text(this, "—", 34, Theme.TEXT, true);
        resultText.setGravity(Gravity.CENTER);
        root.addView(resultText);
        detailText = Theme.text(this, "Prenez une photo de face, à hauteur d'yeux, avec toute la rangée visible.", 12, Theme.MUTED, false);
        detailText.setGravity(Gravity.CENTER);
        detailText.setPadding(Theme.dp(this, 16), 0, Theme.dp(this, 16), Theme.dp(this, 8));
        root.addView(detailText);

        LinearLayout row = new LinearLayout(this);
        row.setPadding(Theme.dp(this, 12), 0, Theme.dp(this, 12), 0);
        Button shot = Theme.button(this, "📷 Prendre la photo", Theme.ACCENT);
        shot.setOnClickListener(v -> shoot());
        row.addView(shot, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        retake = Theme.button(this, "Enregistrer", Theme.BLUE);
        retake.setOnClickListener(v -> save());
        row.addView(retake, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);

        zone = Theme.input(this, "Salle / rangée (ex : 6e A rang 3)", "", android.text.InputType.TYPE_CLASS_TEXT);
        zone.setLayoutParams(Theme.lpMargins(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12, 10, 12, 10));
        root.addView(zone);
        return root;
    }

    private void shoot() {
        if (!CamSupport.hasPermission(this)) {
            Ui.toast(this, "Autorisez la caméra.");
            return;
        }
        progress.setVisibility(View.VISIBLE);
        final CamSupport cs = new CamSupport(this);
        cs.capture(-1, (path, bmp, rot) -> {
            cs.close();
            progress.setVisibility(View.GONE);
            if (bmp == null) { Ui.toast(this, "Capture impossible."); return; }
            photo = rot == 0 ? bmp : Convert.rotate(bmp, rot, false);
            image.setImageBitmap(photo);
            analyze();
        });
    }

    private void analyze() {
        if (photo == null) return;
        resultText.setText("…");
        Ui.bg(() -> {
            Rgb rgb = Convert.fromBitmap(photo, 640);
            Quality q = Quality.measure(cm.ngscan.core.Gray.fromRgb(rgb), true);
            Result r = Counter.estimatePeople(rgb, params);
            Ui.ui(() -> {
                last = r;
                resultText.setText(r.confidence == Result.RED
                        ? "Incertain (" + r.count + " détecté(s))"
                        : (r.count + (r.count == 1 ? " personne estimée" : " personnes estimées")));
                resultText.setTextColor(Ui.colorFor(r.confidence));
                StringBuilder sb = new StringBuilder();
                sb.append("Indice de confiance : ").append(Export.confidenceLabel(r.confidence)).append("\n");
                sb.append("Netteté ").append((int) q.sharpness).append(" · lumière ").append((int) q.brightness)
                        .append(" · inclinaison ").append(Math.round(q.tiltDeg)).append("°\n");
                sb.append("Vérifiez visuellement : corrigez le chiffre ci-dessous si besoin.");
                detailText.setText(sb.toString());
            });
        });
    }

    private void save() {
        if (last == null) {
            Ui.toast(this, "Faites d'abord une photo.");
            return;
        }
        // correction manuelle simple : le chiffre affiché est éditable via la boîte de dialogue
        int n = last.count;
        Location loc = Evidence.lastLocation(this);
        Export.CountRecord r = new Export.CountRecord();
        r.createdAt = Export.now();
        r.label = zone.getText().toString().trim().isEmpty() ? "Personnes" : zone.getText().toString().trim();
        r.kind = "personnes";
        r.count = n;
        r.confidence = last.confidence;
        r.reasons = "Estimation sans IA (têtes par contraste).";
        if (loc != null) { r.latitude = loc.getLatitude(); r.longitude = loc.getLongitude(); }
        String tmpPath = null;
        if (photo != null) {
            Bitmap proof = Evidence.annotate(this, photo, r.label, n, Export.confidenceLabel(last.confidence),
                    r.latitude, r.longitude, r.address, "");
            try {
                File f = new File(Evidence.photosDir(this), "personnes_" + Ui.stamp() + ".jpg");
                FileOutputStream fos = new FileOutputStream(f);
                proof.compress(Bitmap.CompressFormat.JPEG, 90, fos);
                fos.close();
                tmpPath = f.getAbsolutePath();
            } catch (Exception ignored) { }
        }
        final String path = tmpPath;
        final int count = n;
        r.corrected = 0;
        db.insert(r, path);
        Ui.toast(this, "Enregistré : " + count + " personnes (estimation). Corrigez depuis l'historique si besoin.");
        finish();
    }
}

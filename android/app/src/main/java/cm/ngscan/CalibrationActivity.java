package cm.ngscan;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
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

import cm.ngscan.core.Calibration;
import cm.ngscan.core.Params;
import cm.ngscan.core.Rgb;

/** Calibration : pose 1 à 5 objets identiques, l'app règle les seuils automatiquement. */
public class CalibrationActivity extends Activity {
    private Params params;
    private ImageView image;
    private TextView measureText;
    private ProgressBar progress;
    private EditText countInput;
    private Calibration.Measure lastMeasure;
    private Bitmap photo;
    private int pos = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        params = Prefs.load(this);
        setContentView(build());
        updateToggle();
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);
        root.addView(Ui.topBar(this, "Calibration", null, null));

        LinearLayout info = Theme.card(this);
        TextView t = Theme.text(this, "Comment calibrer", 15, Theme.TEXT, true);
        info.addView(t);
        TextView s = Theme.text(this,
                "1. Posez 1 objet sur un fond uni (table sombre, tissu, feuille blanche).\n" +
                        "2. Si vous avez plusieurs objets identiques, posez-les côte à côte sans les coller.\n" +
                        "3. Indiquez le nombre posé, prenez la photo : l'app mesure la surface de référence.\n" +
                        "Ensuite, le comptage divise la surface de chaque tache par cette référence " +
                        "pour trouver les objets collés.", 12, Theme.MUTED, false);
        s.setLineSpacing(0, 1.2f);
        info.addView(s);
        root.addView(info);

        LinearLayout stage = Theme.card(this);
        stage.setPadding(0, 0, 0, 0);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setMinimumHeight(Theme.dp(this, 200));
        stage.addView(image, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 240)));
        progress = new ProgressBar(this);
        progress.setVisibility(View.GONE);
        stage.addView(progress);
        root.addView(stage);

        measureText = Theme.text(this, "Aucune mesure pour l'instant.", 13, Theme.MUTED, false);
        measureText.setPadding(Theme.dp(this, 16), Theme.dp(this, 8), Theme.dp(this, 16), Theme.dp(this, 8));
        root.addView(measureText);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Theme.dp(this, 14), 0, Theme.dp(this, 14), 0);
        row.addView(Theme.text(this, "Objets posés :", 14, Theme.TEXT, false));
        countInput = Theme.input(this, "1", "1", android.text.InputType.TYPE_CLASS_NUMBER);
        row.addView(countInput, new LinearLayout.LayoutParams(Theme.dp(this, 90), ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(row);

        LinearLayout row2 = new LinearLayout(this);
        row2.setPadding(Theme.dp(this, 12), Theme.dp(this, 10), Theme.dp(this, 12), Theme.dp(this, 10));
        Button shot = Theme.button(this, "📷 Mesurer", Theme.ACCENT);
        shot.setOnClickListener(v -> measure());
        row2.addView(shot, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button apply = Theme.button(this, "✓ Appliquer", Theme.BLUE);
        apply.setOnClickListener(v -> apply());
        row2.addView(apply, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row2);

        // type d'objets
        LinearLayout type = Theme.card(this);
        type.addView(Theme.text(this, "Type d'objets", 14, Theme.TEXT, true));
        LinearLayout tr = new LinearLayout(this);
        tr.setOrientation(LinearLayout.HORIZONTAL);
        TextView dark = chip("Sombres sur fond clair", true);
        TextView light = chip("Clairs sur fond sombre", false);
        tr.addView(dark, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tr.addView(light, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        type.addView(tr);
        root.addView(type);
        return root;
    }

    private TextView chip(String label, boolean darkMode) {
        TextView c = Theme.text(this, label, 12, Theme.TEXT, false);
        c.setGravity(Gravity.CENTER);
        c.setPadding(Theme.dp(this, 8), Theme.dp(this, 12), Theme.dp(this, 8), Theme.dp(this, 12));
        c.setBackground(Theme.round(this, Theme.CARD2, 10));
        c.setOnClickListener(v -> {
            boolean isDark = darkMode;
            params.darkObjects = isDark;
            params.lightObjects = !isDark;
            Prefs.save(this, params);
            updateToggle();
        });
        return c;
    }

    private void updateToggle() {
        // rien de complexe : la sélection est visible via le texte d'état
    }

    private void measure() {
        if (!CamSupport.hasPermission(this)) {
            Ui.toast(this, "Autorisez la caméra.");
            return;
        }
        progress.setVisibility(View.VISIBLE);
        final CamSupport cs = new CamSupport(this);
        cs.capture(-1, (path, bmp, rot) -> {
            cs.close();
            progress.setVisibility(View.GONE);
            if (bmp == null) return;
            photo = rot == 0 ? bmp : Convert.rotate(bmp, rot, false);
            image.setImageBitmap(photo);
            int n;
            try {
                n = Math.max(1, Math.min(5, Integer.parseInt(countInput.getText().toString().trim())));
            } catch (Exception e) {
                n = 1;
            }
            final int count = n;
            progress.setVisibility(View.VISIBLE);
            Ui.bg(() -> {
                Rgb rgb = Convert.fromBitmap(photo, 640);
                Calibration.Measure m = Calibration.measure(rgb, params, count);
                Ui.ui(() -> {
                    progress.setVisibility(View.GONE);
                    lastMeasure = m;
                    if (m.area <= 0) {
                        measureText.setText("Impossible de mesurer : placez l'objet sur un fond uni et contrasté.");
                        measureText.setTextColor(Theme.RED);
                    } else {
                        measureText.setText("Surface de référence : " + Math.round(m.area) + " px² · diamètre ≈ "
                                + Math.round(m.diameter) + " px · " + m.blobs + " tache(s) détectée(s) pour "
                                + count + " objet(s).\nAppuyez sur « Appliquer » pour utiliser ce réglage.");
                        measureText.setTextColor(Theme.GREEN);
                    }
                });
            });
        });
    }

    private void apply() {
        if (lastMeasure == null || lastMeasure.area <= 0) {
            Ui.toast(this, "Mesurez d'abord un objet de référence.");
            return;
        }
        int n;
        try {
            n = Math.max(1, Integer.parseInt(countInput.getText().toString().trim()));
        } catch (Exception e) {
            n = 1;
        }
        params = Calibration.apply(params, lastMeasure, n);
        Prefs.save(this, params);
        Ui.toast(this, "Calibration enregistrée : " + Math.round(params.refArea) + " px², morphologie r=" + params.morphRadius);
        setResult(RESULT_OK);
        finish();
    }
}

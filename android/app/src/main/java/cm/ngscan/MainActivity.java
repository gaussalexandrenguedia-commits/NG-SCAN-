package cm.ngscan;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import cm.ngscan.core.Db;
import cm.ngscan.core.Export;
import cm.ngscan.core.Params;

import java.util.ArrayList;
import java.util.List;

/** Écran d'accueil : NG SCAN — comptage d'objets et de personnes, hors-ligne. */
public class MainActivity extends Activity {
    private static final int REQ_PERMS = 41;
    private Db db;
    private TextView stats;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = new Db(this);
        setContentView(build());
        requestPerms();
    }

    private void requestPerms() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT <= 28 &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    private View build() {
        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(Theme.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, Theme.dp(this, 10), 0, Theme.dp(this, 24));

        // En-tête
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Theme.dp(this, 18), Theme.dp(this, 10), Theme.dp(this, 18), Theme.dp(this, 6));
        TextView logo = Theme.text(this, "NG SCAN", 30, Theme.TEXT, true);
        head.addView(logo);
        head.addView(Theme.text(this, "Comptez objets et personnes avec la caméra — 100 % local, sans internet.", 14, Theme.MUTED, false));
        root.addView(head);

        // Statistiques
        LinearLayout st = Theme.card(this);
        st.setOrientation(LinearLayout.HORIZONTAL);
        st.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(Theme.text(this, "Objets comptés (historique local)", 13, Theme.MUTED, false));
        stats = Ui.big(this, "0", Theme.TEXT);
        left.addView(stats);
        st.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        statsSub = Theme.text(this, "0 comptage", 12, Theme.MUTED, false);
        st.addView(statsSub);
        root.addView(st);

        // Actions principales
        root.addView(Theme.section(this, "COMPTER"));
        root.addView(tile("Compter sur photo", "Cadrage assisté, correction au doigt, photo preuve.", "📷", Theme.ACCENT, v -> start(PhotoActivity.class)));
        root.addView(tile("Compter en vidéo (temps réel)", "Suivi sans double comptage + ligne virtuelle entrées/sorties.", "🎥", Theme.BLUE, v -> start(VideoActivity.class)));
        root.addView(tile("Compter des personnes", "Salle de classe / boutique — sans IA, avec alerte de sous-comptage.", "👥", Color.rgb(168, 85, 247), v -> start(PeopleActivity.class)));

        root.addView(Theme.section(this, "OUTILS"));
        root.addView(tile("Calibrer l'objet de référence", "Posez 1 à 5 objets identiques : l'app règle les seuils.", "🎯", Theme.ORANGE, v -> start(CalibrationActivity.class)));
        root.addView(tile("Double comptage", "Deux employés comptent, l'app compare et signale l'écart.", "⚖", Color.rgb(6, 182, 212), v -> start(DoubleCountActivity.class)));
        root.addView(tile("Historique & export PDF / Excel", "Preuves photo horodatées + GPS, analyse par rayon.", "📊", Theme.CARD2, v -> start(HistoryActivity.class)));

        // Pied : limites connues, dit clairement
        LinearLayout lim = Theme.card(this);
        TextView lt = Theme.text(this, "Ce que l'app ne peut pas faire (transparence)", 14, Theme.TEXT, true);
        lim.addView(lt);
        TextView lw = Theme.text(this,
                "• Objets empilés ou cachés : utilisable en comptage assisté, pas en inventaire exact.\n" +
                        "• Ombres fortes, reflets, fond encombré : le seuillage peut se tromper → voyant orange/rouge.\n" +
                        "• Personnes assises et immobiles : la vision classique sous-compte → mode ligne/zones.\n" +
                        "• Objets de tailles très différentes : l'estimation par surface perd son sens.\n" +
                        "Aucune donnée ne quitte le téléphone. Pas de compte, pas de serveur.", 12, Theme.MUTED, false);
        lw.setLineSpacing(0, 1.25f);
        lim.addView(lw);
        root.addView(lim);

        root.addView(tile("À propos / état du moteur", "Version, algorithmes, performances mesurées.", "ⓘ", Theme.CARD, v -> about()));

        sc.addView(root);
        return sc;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private TextView statsSub;

    private void refresh() {
        if (stats != null) {
            int n = db.countAll();
            int total = db.sumAll();
            stats.setText(String.valueOf(total));
            if (statsSub != null) {
                statsSub.setText(n + " comptage" + (n > 1 ? "s" : "") + " enregistré" + (n > 1 ? "s" : ""));
            }
        }
    }

    private LinearLayout tile(String title, String sub, String emoji, int color, View.OnClickListener onClick) {
        LinearLayout c = Theme.card(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setClickable(true);
        c.setOnClickListener(onClick);
        TextView ic = Theme.text(this, emoji, 26, Color.WHITE, true);
        ic.setGravity(Gravity.CENTER);
        ic.setBackground(Theme.round(this, color, 12));
        ic.setLayoutParams(Theme.lpMargins(this, Theme.dp(this, 48), Theme.dp(this, 48), 0, 0, 12, 0));
        c.addView(ic);
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(Theme.text(this, title, 16, Theme.TEXT, true));
        TextView s = Theme.text(this, sub, 12, Theme.MUTED, false);
        s.setLineSpacing(0, 1.15f);
        txt.addView(s);
        c.addView(txt, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return c;
    }

    private void start(Class<?> c) {
        startActivity(new Intent(this, c));
    }

    private void about() {
        SharedPreferences sp = getSharedPreferences("ngscan", MODE_PRIVATE);
        String last = sp.getString("last_perf", "aucune mesure");
        Ui.error(this, "NG SCAN " + BuildConfig.VERSION_NAME,
                "Moteur de vision classique maison (aucune IA, aucun envoi réseau).\n\n" +
                        "Seuillage Otsu / adaptatif / couleur HSV, morphologie, composantes connexes, " +
                        "correction des objets collés par surface de référence, vote sur 10 images, " +
                        "suivi par centroïdes avec ligne virtuelle.\n\n" +
                        "Image analysée : 640 px de côté (≈ 1 image sur 3 en vidéo).\n" +
                        "Dernière performance : " + last + "\n\n" +
                        "Stockage : SQLite + photos dans le dossier privé de l'app.\n" +
                        "Export : CSV (Excel) et HTML imprimable (PDF).\n\n" +
                        "APK de développement : données conservées sur ce téléphone uniquement.");
    }
}

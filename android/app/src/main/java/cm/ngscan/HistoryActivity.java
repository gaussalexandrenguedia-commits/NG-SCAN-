package cm.ngscan;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import cm.ngscan.core.Db;
import cm.ngscan.core.Export;

/** Historique local : liste, inventaire par rayon, export CSV / PDF (HTML imprimable), preuves photo. */
public class HistoryActivity extends Activity {
    private Db db;
    private LinearLayout list;
    private TextView header;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        db = new Db(this);
        setContentView(build());
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);
        root.addView(Ui.topBar(this, "Historique & export", "Effacer", v -> confirmClear()));

        header = Theme.text(this, "", 13, Theme.MUTED, false);
        header.setPadding(Theme.dp(this, 14), Theme.dp(this, 8), Theme.dp(this, 14), Theme.dp(this, 8));
        root.addView(header);

        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(Theme.dp(this, 10), 0, Theme.dp(this, 10), Theme.dp(this, 8));
        Button csv = Theme.button(this, "⬇ CSV (Excel)", Theme.CARD2);
        csv.setOnClickListener(v -> exportCsv());
        actions.addView(csv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button pdf = Theme.button(this, "🖨 PDF", Theme.CARD2);
        pdf.setOnClickListener(v -> exportPdf());
        actions.addView(pdf, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button inv = Theme.button(this, "📦 Inventaire", Theme.CARD2);
        inv.setOnClickListener(v -> inventory());
        actions.addView(inv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(actions);

        ScrollView sc = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, Theme.dp(this, 20));
        sc.addView(list);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        list.removeAllViews();
        List<Export.CountRecord> rows = db.list(200);
        header.setText(rows.size() + " comptage(s) · "
                + rows.stream().mapToInt(r -> r.count).sum() + " objets cumulés · stockage local uniquement");
        if (rows.isEmpty()) {
            list.addView(Theme.text(this, "Aucun comptage enregistré pour l'instant.\nFaites un comptage par photo ou vidéo.", 13, Theme.MUTED, false));
            return;
        }
        for (Export.CountRecord r : rows) {
            list.addView(recordCard(r));
        }
    }

    private View recordCard(Export.CountRecord r) {
        LinearLayout c = Theme.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Theme.text(this, (r.label == null || r.label.isEmpty() ? "Sans nom" : r.label), 15, Theme.TEXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView badge = Theme.text(this, String.valueOf(r.count), 20, Ui.colorFor(r.confidence), true);
        top.addView(badge);
        c.addView(top);
        String meta = r.createdAt + " · " + r.kind + " · " + Export.confidenceLabel(r.confidence)
                + (r.corrected == 1 ? " · corrigé" : "");
        c.addView(Theme.text(this, meta, 11, Theme.MUTED, false));
        if (r.reasons != null && !r.reasons.isEmpty()) {
            String rs = r.reasons.length() > 180 ? r.reasons.substring(0, 180) + "…" : r.reasons;
            c.addView(Theme.text(this, rs, 11, Theme.MUTED, false));
        }
        if (r.latitude != 0 || r.longitude != 0) {
            final double lat = r.latitude, lon = r.longitude;
            TextView gps = Theme.text(this, "📍 " + (r.address == null || r.address.isEmpty()
                    ? String.format(java.util.Locale.US, "%.5f, %.5f", lat, lon) : r.address), 11, Theme.BLUE, false);
            gps.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + lat + "," + lon + "?q=" + lat + "," + lon)));
                } catch (Exception ignored) { }
            });
            c.addView(gps);
        }
        final long id = r.id;
        String photo = db.photoOf(id);
        if (photo != null && !photo.isEmpty()) {
            ImageView iv = new ImageView(this);
            Bitmap bmp = Evidence.decode(photo, 480);
            if (bmp != null) {
                iv.setImageBitmap(bmp);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setPadding(0, Theme.dp(this, 6), 0, 0);
                c.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 160)));
                final String p = photo;
                iv.setOnClickListener(v -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("file://" + p)));
                    } catch (Exception e) {
                        Ui.toast(this, "Aucune galerie disponible.");
                    }
                });
                iv.setOnLongClickListener(v -> {
                    try {
                        java.io.File src = new java.io.File(photo);
                        java.io.File dst = new java.io.File(ShareProvider.exportDir(this), src.getName());
                        java.io.FileInputStream in = new java.io.FileInputStream(src);
                        java.io.FileOutputStream out = new java.io.FileOutputStream(dst);
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        in.close();
                        out.close();
                        Share.share(this, dst, "image/jpeg", "Preuve NG SCAN");
                    } catch (Exception e) {
                        Ui.toast(this, "Partage impossible : " + e.getMessage());
                    }
                    return true;
                });
            } else {
                c.addView(Theme.text(this, "Preuve photo enregistrée", 11, Theme.MUTED, false));
            }
        }
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, Theme.dp(this, 8), 0, 0);
        TextView fix = Theme.text(this, "Corriger le nombre", 12, Theme.BLUE, true);
        fix.setPadding(0, 0, Theme.dp(this, 18), 0);
        fix.setOnClickListener(v -> {
            final android.widget.EditText e = Theme.input(this, "Nombre réel", String.valueOf(r.count),
                    android.text.InputType.TYPE_CLASS_NUMBER);
            new AlertDialog.Builder(this)
                    .setTitle("Correction manuelle")
                    .setMessage("Saisissez le nombre réellement compté : la valeur devient fiable (traçée « corrigé »).")
                    .setView(e)
                    .setPositiveButton("Enregistrer", (d, w) -> {
                        try {
                            r.count = Integer.parseInt(e.getText().toString().trim());
                            r.corrected = 1;
                            r.confidence = 0;
                            r.reasons = (r.reasons == null ? "" : r.reasons + " | ") + "corrigé manuellement";
                            db.update(r);
                            refresh();
                        } catch (Exception ex) {
                            Ui.toast(this, "Nombre invalide.");
                        }
                    })
                    .setNegativeButton("Annuler", null)
                    .show();
        });
        actions.addView(fix);
        TextView del = Theme.text(this, "Supprimer", 12, Theme.RED, true);
        del.setPadding(0, 0, 0, 0);
        del.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Supprimer ce comptage ?")
                .setPositiveButton("Supprimer", (d, w) -> {
                    db.delete(id);
                    refresh();
                })
                .setNegativeButton("Annuler", null)
                .show());
        actions.addView(del);
        c.addView(actions);
        return c;
    }

    private void exportCsv() {
        List<Export.CountRecord> rows = db.list(0);
        if (rows.isEmpty()) { Ui.toast(this, "Rien à exporter."); return; }
        try {
            String csv = Export.csv(rows);
            String name = "ngscan_comptages_" + Ui.stamp() + ".csv";
            java.io.File f = Share.write(this, name, csv.getBytes("UTF-8"));
            Share.share(this, f, "text/csv", "NG SCAN — comptages");
        } catch (Exception e) {
            Ui.toast(this, "Export CSV impossible : " + e.getMessage());
        }
    }

    /** Rapport HTML autonome : ouvert dans le navigateur → « Imprimer » → « Enregistrer en PDF ». */
    private void exportPdf() {
        List<Export.CountRecord> rows = db.list(0);
        if (rows.isEmpty()) { Ui.toast(this, "Rien à exporter."); return; }
        try {
            String html = Export.html("Rapport de comptages — NG SCAN", rows,
                    db.countAll() + " comptages, " + db.sumAll() + " objets");
            String name = "ngscan_rapport_" + Ui.stamp() + ".html";
            java.io.File f = Share.write(this, name, html.getBytes("UTF-8"));
            Share.share(this, f, "text/html", "NG SCAN — rapport (imprimer en PDF)");
            Ui.toast(this, "Choisissez votre navigateur puis « Imprimer » → « Enregistrer en PDF ».");
        } catch (Exception e) {
            Ui.toast(this, "Export impossible : " + e.getMessage());
        }
    }

    private void inventory() {
        List<String[]> rows = db.byLabel();
        if (rows.isEmpty()) { Ui.toast(this, "Aucun rayon enregistré."); return; }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Theme.dp(this, 16), Theme.dp(this, 16), Theme.dp(this, 16), Theme.dp(this, 16));
        content.setBackgroundColor(Theme.BG);
        content.addView(Theme.text(this, "Inventaire par rayon / produit", 18, Theme.TEXT, true));
        content.addView(Theme.text(this, "Total cumulé des comptages enregistrés (pas la dernière valeur).", 11, Theme.MUTED, false));
        int total = 0;
        for (String[] r : rows) {
            LinearLayout line = new LinearLayout(this);
            line.setPadding(0, Theme.dp(this, 10), 0, Theme.dp(this, 10));
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView n = Theme.text(this, r[0], 14, Theme.TEXT, false);
            line.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView q = Theme.text(this, r[1] + " · " + r[2] + " comptage(s)", 14, Theme.GREEN, true);
            line.addView(q);
            total += Integer.parseInt(r[1]);
            content.addView(line);
        }
        content.addView(Theme.text(this, "TOTAL : " + total + " objets", 16, Theme.TEXT, true));
        ScrollView sc = new ScrollView(this);
        sc.addView(content);
        new AlertDialog.Builder(this).setView(sc).setPositiveButton("Fermer", null).show();
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("Effacer tout l'historique ?")
                .setMessage("Les comptages et repères de zones seront supprimés. Les photos preuves restent dans le stockage de l'app.")
                .setPositiveButton("Effacer", (d, w) -> {
                    db.clearAll();
                    refresh();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }
}

package cm.ngscan;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import cm.ngscan.core.Db;
import cm.ngscan.core.DoubleCount;
import cm.ngscan.core.Export;

/** Double comptage : deux personnes comptent le même rayon, l'app compare et signale l'écart. */
public class DoubleCountActivity extends Activity {
    private EditText label, a, b;
    private TextView verdict;
    private Db db;

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        db = new Db(this);
        setContentView(build());
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);
        root.addView(Ui.topBar(this, "Double comptage", null, null));

        LinearLayout card = Theme.card(this);
        card.addView(Theme.text(this, "Protocole (2 minutes)", 15, Theme.TEXT, true));
        TextView p = Theme.text(this,
                "• Personne A compte le rayon sans regarder B.\n" +
                        "• Personne B recompte indépendamment (sans voir le chiffre de A).\n" +
                        "• Saisissez les deux résultats : l'app calcule l'écart et son verdict.\n" +
                        "• Écart accepté : 2 % ou 1 objet. Au-delà, reprise par zones (photo + correction).", 12, Theme.MUTED, false);
        p.setLineSpacing(0, 1.2f);
        card.addView(p);
        root.addView(card);

        label = Theme.input(this, "Produit / rayon", "", android.text.InputType.TYPE_CLASS_TEXT);
        label.setLayoutParams(Theme.lpMargins(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12, 10, 12, 0));
        root.addView(label);

        LinearLayout row = new LinearLayout(this);
        row.setPadding(Theme.dp(this, 12), Theme.dp(this, 10), Theme.dp(this, 12), 0);
        a = Theme.input(this, "Comptage A", "", android.text.InputType.TYPE_CLASS_NUMBER);
        row.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        b = Theme.input(this, "Comptage B", "", android.text.InputType.TYPE_CLASS_NUMBER);
        row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);

        verdict = Theme.text(this, "Saisissez les deux comptages.", 14, Theme.MUTED, false);
        verdict.setBackground(Theme.round(this, Theme.CARD, 12));
        verdict.setPadding(Theme.dp(this, 14), Theme.dp(this, 14), Theme.dp(this, 14), Theme.dp(this, 14));
        verdict.setLayoutParams(Theme.lpMargins(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12, 12, 12, 0));
        root.addView(verdict);

        Button calc = Theme.button(this, "Comparer", Theme.ACCENT);
        calc.setOnClickListener(v -> compare());
        calc.setLayoutParams(Theme.lpMargins(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12, 14, 12, 0));
        root.addView(calc);

        Button save = Theme.button(this, "Enregistrer le comptage validé", Theme.BLUE);
        save.setOnClickListener(v -> save());
        save.setLayoutParams(Theme.lpMargins(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12, 8, 12, 0));
        root.addView(save);
        return root;
    }

    private DoubleCount dc;

    private void compare() {
        try {
            int va = Integer.parseInt(a.getText().toString().trim());
            int vb = Integer.parseInt(b.getText().toString().trim());
            dc = new DoubleCount(va, vb);
            verdict.setText(dc.verdict() + "\n\n" + dc.retainedLabel());
            verdict.setTextColor(dc.agree() ? Theme.GREEN : Theme.ORANGE);
        } catch (Exception e) {
            Ui.toast(this, "Saisissez les deux nombres.");
        }
    }

    private void save() {
        if (dc == null) {
            compare();
            if (dc == null) return;
        }
        Export.CountRecord r = new Export.CountRecord();
        r.createdAt = Export.now();
        r.label = label.getText().toString().trim().isEmpty() ? "Double comptage" : label.getText().toString().trim();
        r.kind = "double";
        r.count = dc.retained();
        r.confidence = dc.agree() ? 0 : 1;
        r.reasons = "A=" + dc.a + " | B=" + dc.b + " | " + dc.verdict();
        r.note = dc.agree() ? "concordant" : "écart à vérifier";
        db.insert(r, null);
        Ui.toast(this, "Enregistré : " + dc.retained() + (dc.agree() ? " (validé)" : " (provisoire)"));
        finish();
    }
}

package cm.ngscan;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Petits composants : badge de confiance, barre du haut, partage de fichiers, erreurs. */
public final class Ui {
    private Ui() {}

    public static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_LONG).show();
    }

    public static String badgeText(Context c, int confidence) {
        return confidence == 0 ? "● vert — fiable" : confidence == 1 ? "● orange — à vérifier" : "● rouge — incertain";
    }

    public static void bg(Runnable r) {
        new Thread(r).start();
    }

    public static void ui(Runnable r) {
        MAIN.post(r);
    }

    public static int colorFor(int confidence) {
        return confidence == 0 ? Theme.GREEN : confidence == 1 ? Theme.ORANGE : Theme.RED;
    }

    public static TextView badge(Context c, String label, int confidence) {
        TextView t = Theme.text(c, label, 13, Color.WHITE, true);
        GradientDrawable d = Theme.round(c, colorFor(confidence), 12);
        t.setBackground(d);
        t.setPadding(Theme.dp(c, 10), Theme.dp(c, 6), Theme.dp(c, 10), Theme.dp(c, 6));
        return t;
    }

    /** Barre supérieure : flèche retour + titre + action à droite. */
    public static LinearLayout topBar(final Activity a, String title, String action, View.OnClickListener onAction) {
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Theme.CARD);
        bar.setPadding(Theme.dp(a, 8), Theme.dp(a, 8), Theme.dp(a, 8), Theme.dp(a, 8));
        TextView back = Theme.text(a, "←", 24, Theme.TEXT, true);
        back.setPadding(Theme.dp(a, 10), 0, Theme.dp(a, 12), 0);
        back.setOnClickListener(v -> a.finish());
        bar.addView(back);
        TextView t = Theme.text(a, title, 17, Theme.TEXT, true);
        bar.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (action != null) {
            TextView act = Theme.text(a, action, 14, Theme.GREEN, true);
            act.setPadding(Theme.dp(a, 10), Theme.dp(a, 6), Theme.dp(a, 6), Theme.dp(a, 6));
            act.setOnClickListener(onAction);
            bar.addView(act);
        }
        return bar;
    }

    public static void error(Activity a, String title, String msg) {
        new AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .show();
    }

    public static String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
    }

    public static TextView big(Context c, String s, int color) {
        TextView t = Theme.text(c, s, 36, color, true);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return t;
    }
}

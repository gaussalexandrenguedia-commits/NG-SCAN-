package cm.ngscan;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

/** Construit les vues par code : thème sombre, voyants vert/orange/rouge. RGBA only. */
public final class Theme {
    public static final int BG = Color.rgb(13, 17, 23);
    public static final int CARD = Color.rgb(24, 30, 39);
    public static final int CARD2 = Color.rgb(32, 40, 52);
    public static final int TEXT = Color.rgb(232, 238, 246);
    public static final int MUTED = Color.rgb(148, 163, 184);
    public static final int ACCENT = Color.rgb(34, 197, 94);
    public static final int GREEN = Color.rgb(34, 197, 94);
    public static final int ORANGE = Color.rgb(245, 158, 11);
    public static final int RED = Color.rgb(239, 68, 68);
    public static final int BLUE = Color.rgb(59, 130, 246);

    private Theme() {}

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable roundStroke(Context c, int color, float radiusDp, int stroke, int strokeColor) {
        GradientDrawable d = round(c, color, radiusDp);
        d.setStroke(dp(c, stroke), strokeColor);
        return d;
    }

    public static TextView text(Context c, String s, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        return t;
    }

    public static TextView title(Context c, String s) {
        TextView t = text(c, s, 20, TEXT, true);
        t.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 4));
        return t;
    }

    public static TextView section(Context c, String s) {
        TextView t = text(c, s, 12, MUTED, true);
        t.setPadding(dp(c, 14), dp(c, 16), dp(c, 14), dp(c, 6));
        return t;
    }

    public static Button button(Context c, String s, int bg) {
        Button b = new Button(c);
        b.setText(s);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(bg == ACCENT ? Color.rgb(6, 20, 10) : TEXT);
        b.setBackground(round(c, bg, 12));
        b.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        return b;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(c, CARD, 14));
        int p = dp(c, 12);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        l.setLayoutParams(lp);
        return l;
    }

    public static ScrollView scroll(Context c, View content) {
        ScrollView s = new ScrollView(c);
        s.setBackgroundColor(BG);
        s.addView(content);
        return s;
    }

    public static EditText input(Context c, String hint, String value, int inputType) {
        EditText e = new EditText(c);
        e.setHint(hint);
        if (value != null) e.setText(value);
        e.setInputType(inputType);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(15);
        e.setBackground(roundStroke(c, CARD2, 10, 1, Color.rgb(55, 65, 81)));
        e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        return e;
    }

    public static RadioButton radio(Context c, String s, boolean checked) {
        RadioButton r = new RadioButton(c);
        r.setText(s);
        r.setTextColor(TEXT);
        r.setTextSize(14);
        r.setChecked(checked);
        return r;
    }

    public static SeekBar seek(Context c, int max, int value, SeekBar.OnSeekBarChangeListener l) {
        SeekBar s = new SeekBar(c);
        s.setMax(max);
        s.setProgress(value);
        s.setOnSeekBarChangeListener(l);
        return s;
    }

    public static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(c, 4), 0, dp(c, 4));
        return r;
    }

    public static LinearLayout.LayoutParams lp(int w, int h, int weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h, weight);
        return lp;
    }

    public static LinearLayout.LayoutParams lpMargins(Context c, int w, int h, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(dp(c, left), dp(c, top), dp(c, right), dp(c, bottom));
        return lp;
    }

    public static String fmtCount(int n) {
        return n + (n == 1 ? " objet" : " objets");
    }
}

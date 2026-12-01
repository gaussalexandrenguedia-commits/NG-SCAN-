package cm.ngscan;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Ligne virtuelle (entrées / sorties) superposée à l'aperçu.
 * Glisser le long de la ligne pour la déplacer : les extrémités se déplacent librement.
 */
public final class LineView extends View {
    public interface Listener {
        void onLineChanged(float x1, float y1, float x2, float y2);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    public float x1 = 0.12f, y1 = 0.55f, x2 = 0.88f, y2 = 0.55f;
    private int drag = -1;
    private Listener listener;
    public boolean enabled = true;

    public LineView(Context c) {
        super(c);
        p.setColor(Color.rgb(255, 230, 0));
        p.setStrokeWidth(Theme.dp(c, 3));
        p.setStyle(Paint.Style.STROKE);
        handle.setColor(Color.WHITE);
        handle.setStyle(Paint.Style.FILL);
    }

    public void setListener(Listener l) { listener = l; }

    public void setLine(float a, float b, float c, float d) {
        x1 = a; y1 = b; x2 = c; y2 = d;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!enabled) return;
        float ax = x1 * getWidth(), ay = y1 * getHeight();
        float bx = x2 * getWidth(), by = y2 * getHeight();
        c.drawLine(ax, ay, bx, by, p);
        float s = Theme.dp(getContext(), 7);
        c.drawCircle(ax, ay, s, handle);
        c.drawCircle(bx, by, s, handle);
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.rgb(255, 230, 0));
        text.setTextSize(Theme.dp(getContext(), 12));
        text.setFakeBoldText(true);
        c.drawText("ligne virtuelle : glissez pour déplacer", 16, ay > getHeight() / 2 ? ay - 12 : ay + 22, text);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!enabled) return false;
        float ax = x1 * getWidth(), ay = y1 * getHeight();
        float bx = x2 * getWidth(), by = y2 * getHeight();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float da = (float) Math.hypot(e.getX() - ax, e.getY() - ay);
                float db = (float) Math.hypot(e.getX() - bx, e.getY() - by);
                float dc = distToSegment(e.getX(), e.getY(), ax, ay, bx, by);
                if (da < Theme.dp(getContext(), 28)) drag = 1;
                else if (db < Theme.dp(getContext(), 28)) drag = 2;
                else if (dc < Theme.dp(getContext(), 36)) drag = 3;
                return drag > 0;
            }
            case MotionEvent.ACTION_MOVE: {
                if (drag == 1) {
                    x1 = clamp(e.getX() / getWidth()); y1 = clamp(e.getY() / getHeight());
                } else if (drag == 2) {
                    x2 = clamp(e.getX() / getWidth()); y2 = clamp(e.getY() / getHeight());
                } else if (drag == 3) {
                    float nx = clamp(e.getX() / getWidth()), ny = clamp(e.getY() / getHeight());
                    float dx = nx - (x1 + x2) / 2, dy = ny - (y1 + y2) / 2;
                    x1 += dx; y1 += dy; x2 += dx; y2 += dy;
                }
                invalidate();
                if (listener != null) listener.onLineChanged(x1, y1, x2, y2);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                drag = -1;
                if (listener != null) listener.onLineChanged(x1, y1, x2, y2);
                return true;
            }
        }
        return false;
    }

    private static float clamp(float v) {
        return v < 0.03f ? 0.03f : (v > 0.97f ? 0.97f : v);
    }

    private static float distToSegment(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay;
        float len2 = dx * dx + dy * dy;
        if (len2 < 1) return (float) Math.hypot(px - ax, py - ay);
        float t = ((px - ax) * dx + (py - ay) * dy) / len2;
        t = Math.max(0, Math.min(1, t));
        return (float) Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }
}

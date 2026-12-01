package cm.ngscan;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Affiche une photo avec les objets détectés (rectangles verts / orange) et permet
 * la correction manuelle : appui = ajouter un point, appui long = retirer le point le plus proche.
 */
public final class PhotoView extends View {
    public interface Listener {
        void onChanged(int added, int removed);
    }

    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plusMinus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cross = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<RectF> boxes = new ArrayList<>();
    private List<Boolean> warn = new ArrayList<>();
    private float srcW = 1, srcH = 1;
    private final List<RectF> added = new ArrayList<>();
    private final List<RectF> removed = new ArrayList<>();
    private RectF imageRect = new RectF();
    private Listener listener;

    private int mode = 0; // 0 = ajouter, 1 = retirer

    public PhotoView(Context c) {
        super(c);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(Theme.dp(c, 2.4f));
        dot.setStyle(Paint.Style.FILL);
        plusMinus.setStyle(Paint.Style.FILL);
        cross.setStyle(Paint.Style.STROKE);
        cross.setStrokeWidth(Theme.dp(c, 3));
        label.setTextSize(Theme.dp(c, 11));
        label.setColor(Color.WHITE);
        label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
    }

    public void setListener(Listener l) { listener = l; }

    public void setBoxes(List<RectF> b, List<Boolean> w) {
        setBoxes(b, w, 1, 1);
    }

    /** @param w0,h0 dimensions de l'image analysée (coordonnées des rectangles). */
    public void setBoxes(List<RectF> b, List<Boolean> w, int w0, int h0) {
        boxes = b == null ? new ArrayList<>() : b;
        warn = w == null ? new ArrayList<>() : w;
        srcW = Math.max(1, w0);
        srcH = Math.max(1, h0);
        invalidate();
    }

    public void setMode(int m) { mode = m; }

    public int addedCount() { return added.size(); }
    public int removedCount() { return removed.size(); }

    public List<float[]> addedNorm() { return norm(added); }
    public List<float[]> removedNorm() { return norm(removed); }

    private List<float[]> norm(List<RectF> list) {
        List<float[]> out = new ArrayList<>();
        float w = Math.max(1, imageRect.width()), h = Math.max(1, imageRect.height());
        for (RectF r : list) out.add(new float[]{(r.centerX() - imageRect.left) / w, (r.centerY() - imageRect.top) / h});
        return out;
    }

    public void clearMarks() {
        added.clear();
        removed.clear();
        invalidate();
        if (listener != null) listener.onChanged(added.size(), removed.size());
    }

    public void undo() {
        if (!added.isEmpty()) added.remove(added.size() - 1);
        else if (!removed.isEmpty()) removed.remove(removed.size() - 1);
        invalidate();
        if (listener != null) listener.onChanged(added.size(), removed.size());
    }

    public void setImageRect(RectF r) {
        imageRect = r;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float kx = imageRect.width() / srcW;
        float ky = imageRect.height() / srcH;
        for (int i = 0; i < boxes.size(); i++) {
            RectF b = boxes.get(i);
            RectF m = new RectF(imageRect.left + b.left * kx, imageRect.top + b.top * ky,
                    imageRect.left + b.right * kx, imageRect.top + b.bottom * ky);
            frame.setColor(warn.size() > i && warn.get(i) ? Theme.ORANGE : Theme.GREEN);
            c.drawRect(m, frame);
            c.drawCircle(m.centerX(), m.top + Theme.dp(getContext(), 6), Theme.dp(getContext(), 5), dot);
        }
        for (RectF r : added) {
            dot.setColor(Theme.BLUE);
            c.drawCircle(r.centerX(), r.centerY(), Theme.dp(getContext(), 11), dot);
            plusMinus.setColor(Color.WHITE);
            c.drawRect(r.centerX() - Theme.dp(getContext(), 6), r.centerY() - Theme.dp(getContext(), 1.5f),
                    r.centerX() + Theme.dp(getContext(), 6), r.centerY() + Theme.dp(getContext(), 1.5f), plusMinus);
            c.drawRect(r.centerX() - Theme.dp(getContext(), 1.5f), r.centerY() - Theme.dp(getContext(), 6),
                    r.centerX() + Theme.dp(getContext(), 1.5f), r.centerY() + Theme.dp(getContext(), 6), plusMinus);
        }
        for (RectF r : removed) {
            cross.setColor(Theme.RED);
            float s = Theme.dp(getContext(), 9);
            c.drawLine(r.centerX() - s, r.centerY() - s, r.centerX() + s, r.centerY() + s, cross);
            c.drawLine(r.centerX() + s, r.centerY() - s, r.centerX() - s, r.centerY() + s, cross);
        }
    }

    private float downX, downY;
    private long downTime;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downTime = System.currentTimeMillis();
                return true;
            case MotionEvent.ACTION_UP:
                if (!imageRect.contains(e.getX(), e.getY())) return true;
                boolean longPress = System.currentTimeMillis() - downTime > 420;
                boolean remove = longPress || mode == 1;
                if (remove) {
                    removed.add(new RectF(e.getX() - 1, e.getY() - 1, e.getX() + 1, e.getY() + 1));
                } else {
                    added.add(new RectF(e.getX() - 1, e.getY() - 1, e.getX() + 1, e.getY() + 1));
                }
                invalidate();
                if (listener != null) listener.onChanged(added.size(), removed.size());
                return true;
        }
        return super.onTouchEvent(e);
    }
}

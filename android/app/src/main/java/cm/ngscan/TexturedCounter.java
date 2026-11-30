package cm.ngscan;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.camera2.CameraCharacteristics;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import cm.ngscan.core.BlobAnalyzer;

/**
 * Superposition des blobs détectés sur l'aperçu (TextureView). Tient compte de la
 * rotation capteur → écran, du recadrage et du miroir éventuel.
 */
final class TexturedCounter extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<BlobAnalyzer.Blob> blobs = new ArrayList<>();
    private int imgW = 1, imgH = 1, rot = 0;

    TexturedCounter(Context c) {
        super(c);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Theme.dp(c, 2));
        p.setColor(Color.rgb(0, 230, 140));
    }

    void setBlobs(List<BlobAnalyzer.Blob> b, int w, int h, int rot, int viewW, int viewH) {
        this.blobs = b == null ? new ArrayList<>() : b;
        this.imgW = Math.max(1, w);
        this.imgH = Math.max(1, h);
        this.rot = rot;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int vw = getWidth(), vh = getHeight();
        if (vw == 0 || vh == 0 || blobs.isEmpty()) return;
        boolean swap = rot == 90 || rot == 270;
        float dispW = swap ? imgH : imgW;
        float dispH = swap ? imgW : imgH;
        float k = Math.max(vw / dispW, vh / dispH); // aperçu en "cover"
        float offX = (vw - dispW * k) / 2f, offY = (vh - dispH * k) / 2f;
        for (BlobAnalyzer.Blob b : blobs) {
            float x0 = b.minX, y0 = b.minY, x1 = b.maxX, y1 = b.maxY;
            float sx0, sy0, sx1, sy1;
            switch (rot) {
                case 90:  sx0 = imgH - y1; sy0 = x0; sx1 = imgH - y0; sy1 = x1; break;
                case 180: sx0 = imgW - x1; sy0 = imgH - y1; sx1 = imgW - x0; sy1 = imgH - y0; break;
                case 270: sx0 = y0; sy0 = imgW - x1; sx1 = y1; sy1 = imgW - x0; break;
                default:  sx0 = x0; sy0 = y0; sx1 = x1; sy1 = y1; break;
            }
            RectF r = new RectF(offX + sx0 * k, offY + sy0 * k, offX + sx1 * k, offY + sy1 * k);
            p.setColor(b.big || b.small ? Theme.ORANGE : Color.rgb(0, 230, 140));
            c.drawRect(r, p);
        }
    }
}

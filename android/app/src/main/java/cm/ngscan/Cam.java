package cm.ngscan;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.graphics.Matrix;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Caméra arrière via Camera2 : aperçu TextureView + flux YUV 640 px pour l'analyse.
 * Pas de dépendance externe, fonctionne hors-ligne.
 */
public final class Cam {
    public interface FrameListener {
        /** @param y plat, @param u plat, @param v plat (u/v peuvent être null si NV21 fusionné) */
        void onFrame(byte[] y, byte[] u, byte[] v, int w, int h, int rotationDeg);
    }

    public interface SizeListener {
        void onReady(int previewW, int previewH);
    }

    private final Activity activity;
    private final TextureView texture;
    private final HandlerThread thread;
    private final Handler handler;
    private CameraDevice device;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Size analysisSize = new Size(640, 480);
    private Size previewSize = new Size(1280, 720);
    private int sensorRotation = 0;
    private String cameraId;
    private FrameListener listener;
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private boolean started;

    public Cam(Activity a, TextureView t) {
        this.activity = a;
        this.texture = t;
        this.thread = new HandlerThread("ngscan-cam");
        this.thread.start();
        this.handler = new Handler(thread.getLooper());
    }

    public int sensorRotation() { return sensorRotation; }

    public boolean hasPermission() {
        return activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    public void setListener(FrameListener l) { this.listener = l; }

    /** Pour l'écran photo : vrai si une frame est libre. */
    public boolean tryAcquire() {
        return busy.compareAndSet(false, true);
    }

    public void release() {
        busy.set(false);
    }

    public void start() {
        if (!hasPermission()) return;
        started = true;
        if (texture.isAvailable()) openCamera();
        else texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) { openCamera(); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }
        });
    }

    private void openCamera() {
        try {
            CameraManager cm = (CameraManager) activity.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            cameraId = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    sensorRotation = cc.get(CameraCharacteristics.SENSOR_ORIENTATION) == null ? 0
                            : cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
                    StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if (map != null) {
                        Size best = choose(map.getOutputSizes(ImageFormat.YUV_420_888), 640);
                        if (best == null) best = choose(map.getOutputSizes(ImageFormat.JPEG), 640);
                        if (best != null) analysisSize = best;
                        // même ratio que l'analyse : indispensable pour que les contours
                        // dessinés par-dessus l'aperçu tombent sur les objets
                        Size preview = chooseSameAspect(map.getOutputSizes(SurfaceTexture.class), analysisSize);
                        if (preview != null) {
                            previewSize = preview;
                            if (texture.getSurfaceTexture() != null) {
                                texture.getSurfaceTexture().setDefaultBufferSize(
                                        Math.min(preview.getWidth(), 1440), Math.min(preview.getHeight(), 1080));
                            }
                        }
                    }
                    break;
                }
            }
            if (cameraId == null) return;
            if (activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
            cm.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice camera) {
                    device = camera;
                    createSession();
                }
                @Override public void onDisconnected(CameraDevice camera) { camera.close(); device = null; }
                @Override public void onError(CameraDevice camera, int error) { camera.close(); device = null; }
            }, handler);
        } catch (Exception e) {
            android.util.Log.w("NGSCAN", "caméra: " + e.getMessage());
        }
    }

    /** Taille d'aperçu de même ratio que l'image d'analyse (sinon contours décalés). */
    private static Size chooseSameAspect(Size[] sizes, Size ref) {
        if (sizes == null || sizes.length == 0) return null;
        double target = ref.getWidth() / (double) ref.getHeight();
        Size best = null;
        double bestScore = Double.MAX_VALUE;
        for (Size s : sizes) {
            long px = (long) s.getWidth() * s.getHeight();
            if (px > 2_500_000) continue;
            double ar = s.getWidth() / (double) s.getHeight();
            double score = Math.abs(Math.log(ar / target)) * 10 + Math.abs(Math.log(px / 900_000.0)) * 0.05;
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best != null ? best : choose(sizes, 1280);
    }

    private static Size choose(Size[] sizes, int max) {
        if (sizes == null) return null;
        Size best = null;
        for (Size s : sizes) {
            long px = (long) s.getWidth() * s.getHeight();
            if (px > 400000) continue; // on reste léger pour l'analyse
            if (best == null || px > (long) best.getWidth() * best.getHeight()) {
                if (s.getWidth() <= max * 2) best = s;
            }
        }
        if (best == null) best = sizes[0];
        return best;
    }

    private void createSession() {
        try {
            if (listener == null) {
                // Aperçu seul (écran photo) : pas de flux d'analyse
                openPreviewOnly();
                return;
            }
            reader = ImageReader.newInstance(analysisSize.getWidth(), analysisSize.getHeight(),
                    ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(ir -> {
                Image img = null;
                try {
                    img = ir.acquireLatestImage();
                    if (img == null) return;
                    if (!busy.compareAndSet(false, true)) return;
                    byte[] y, u, v;
                    int w = img.getWidth(), h = img.getHeight();
                    Image.Plane[] planes = img.getPlanes();
                    y = bytes(planes[0]);
                    u = bytes(planes[1]);
                    v = bytes(planes[2]);
                    int rot = sensorRotation;
                    if (listener != null) listener.onFrame(y, u, v, w, h, rot);
                } catch (Throwable t) {
                    busy.set(false);
                } finally {
                    if (img != null) img.close();
                }
            }, handler);
            SurfaceTexture st = texture.getSurfaceTexture();
            if (st == null) return;
            applyPreviewTransform();
            Surface surface = new Surface(st);
            CaptureRequest.Builder req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            req.addTarget(surface);
            req.addTarget(reader.getSurface());
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            req.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            try {
                req.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new android.util.Range<>(15, 30));
            } catch (Exception ignored) {
                // certains appareils n'acceptent pas cette plage : on garde le réglage par défaut
            }
            device.createCaptureSession(Arrays.asList(surface, reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession s) {
                            session = s;
                            try {
                                session.setRepeatingRequest(req.build(), null, handler);
                            } catch (Exception ignored) {
                            }
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession s) { }
                    }, handler);
        } catch (CameraAccessException | IllegalStateException e) {
            // la caméra sera réouverte au prochain passage
        }
    }

    private void openPreviewOnly() {
        try {
            SurfaceTexture st = texture.getSurfaceTexture();
            if (st == null) return;
            applyPreviewTransform();
            Surface surface = new Surface(st);
            CaptureRequest.Builder req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            req.addTarget(surface);
            req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            req.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            device.createCaptureSession(java.util.Collections.singletonList(surface),
                    new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession s) {
                            session = s;
                            try {
                                s.setRepeatingRequest(req.build(), null, handler);
                            } catch (Exception ignored) { }
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession s) { }
                    }, handler);
        } catch (Exception ignored) { }
    }

    private static byte[] bytes(Image.Plane p) {
        ByteBuffer b = p.getBuffer();
        byte[] out = new byte[b.remaining()];
        b.get(out);
        return out;
    }

    /**
     * Oriente l'aperçu : rotation capteur - rotation écran, puis mise à l'échelle « cover ».
     * Sans cela, l'aperçu apparaît couché sur la majorité des téléphones.
     */
    private void applyPreviewTransform() {
        int vw = texture.getWidth(), vh = texture.getHeight();
        if (vw == 0 || vh == 0) return;
        int rot = (sensorRotation - displayDegrees() + 360) % 360;
        Matrix m = new Matrix();
        float rw = (rot % 180 == 0) ? previewSize.getWidth() : previewSize.getHeight();
        float rh = (rot % 180 == 0) ? previewSize.getHeight() : previewSize.getWidth();
        float scale = Math.max(vw / rw, vh / rh);
        m.postRotate(rot, vw / 2f, vh / 2f);
        m.postScale(scale, scale, vw / 2f, vh / 2f);
        texture.setTransform(m);
    }

    private int displayDegrees() {
        int r = activity.getWindowManager().getDefaultDisplay().getRotation();
        return r == Surface.ROTATION_90 ? 90 : r == Surface.ROTATION_180 ? 180 : r == Surface.ROTATION_270 ? 270 : 0;
    }

    public void stop() {
        try {
            if (session != null) session.close();
        } catch (Exception ignored) { }
        session = null;
        if (device != null) device.close();
        device = null;
        if (reader != null) reader.close();
        reader = null;
    }

    /** Orientation d'affichage de l'aperçu (rotation du téléphone + capteur). */
    /** Rotation à appliquer aux photos prises (sensor - écran). */
    public int displayRotation() {
        return (sensorRotation - displayDegrees() + 360) % 360;
    }

    public void close() {
        stop();
        thread.quitSafely();
    }
}

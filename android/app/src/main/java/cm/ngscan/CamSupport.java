package cm.ngscan;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Surface;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.Collections;

/**
 * Capture d'une photo JPEG haute définition (autofocus) pour le comptage par photo
 * et les preuves. Utilise Camera2 directement.
 */
public final class CamSupport {
    public interface Callback {
        void onCaptured(String filePath, Bitmap bitmap, int rotationDeg);
    }

    private final Activity activity;
    private CameraDevice device;
    private ImageReader reader;
    private HandlerThread thread;
    private Handler handler;
    private int sensorRotation;

    public CamSupport(Activity a) {
        activity = a;
    }

    public static boolean hasPermission(Context c) {
        return c.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    /** @param screenRotationDeg rotation de l'écran (0/90/180/270), PAS l'orientation capteur. */
    public void capture(final int screenRotationDeg, final Callback cb) {
        thread = new HandlerThread("ngscan-shot");
        thread.start();
        handler = new Handler(thread.getLooper());
        try {
            CameraManager cm = (CameraManager) activity.getSystemService(Context.CAMERA_SERVICE);
            String id = null;
            Size jpeg = null;
            for (String cid : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(cid);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    id = cid;
                    Integer sr = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
                    sensorRotation = sr == null ? 0 : sr;
                    StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if (map != null) jpeg = bestJpeg(map.getOutputSizes(ImageFormat.JPEG));
                    break;
                }
            }
            if (id == null || jpeg == null) {
                cb.onCaptured(null, null, 0);
                return;
            }
            reader = ImageReader.newInstance(jpeg.getWidth(), jpeg.getHeight(), ImageFormat.JPEG, 1);
            final int finalRotation = screenRotationDeg >= 0 ? screenRotationDeg : displayDegrees();
            reader.setOnImageAvailableListener(ir -> {
                Image img = null;
                try {
                    img = ir.acquireLatestImage();
                    if (img == null) return;
                    ByteBuffer buf = img.getPlanes()[0].getBuffer();
                    byte[] data = new byte[buf.remaining()];
                    buf.get(data);
                    File f = new File(Evidence.photosDir(activity), "prise_" + Ui.stamp() + "_" + System.currentTimeMillis() + ".jpg");
                    FileOutputStream fos = new FileOutputStream(f);
                    fos.write(data);
                    fos.close();
                    Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (bmp != null) bmp = downscale(bmp, 1600);
                    // photo JPEG enregistrée dans l'orientation du capteur : rotation à appliquer
                    int rot = ((sensorRotation - finalRotation) % 360 + 360) % 360;
                    cb.onCaptured(f.getAbsolutePath(), bmp, rot);
                } catch (Exception e) {
                    cb.onCaptured(null, null, 0);
                } finally {
                    if (img != null) img.close();
                    close();
                }
            }, handler);
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice cam) {
                    device = cam;
                    try {
                        final CaptureRequest.Builder req = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                        req.addTarget(reader.getSurface());
                        req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        req.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                        cam.createCaptureSession(Collections.singletonList(reader.getSurface()),
                                new CameraCaptureSession.StateCallback() {
                                    @Override public void onConfigured(CameraCaptureSession s) {
                                        try {
                                            s.capture(req.build(), null, handler);
                                        } catch (Exception e) {
                                            cb.onCaptured(null, null, 0);
                                        }
                                    }
                                    @Override public void onConfigureFailed(CameraCaptureSession s) {
                                        cb.onCaptured(null, null, 0);
                                    }
                                }, handler);
                    } catch (Exception e) {
                        cb.onCaptured(null, null, 0);
                    }
                }
                @Override public void onDisconnected(CameraDevice cam) { cam.close(); }
                @Override public void onError(CameraDevice cam, int error) {
                    cam.close();
                    cb.onCaptured(null, null, 0);
                }
            }, handler);
        } catch (Exception e) {
            cb.onCaptured(null, null, 0);
        }
    }

    private int displayDegrees() {
        int r = activity.getWindowManager().getDefaultDisplay().getRotation();
        return r == Surface.ROTATION_90 ? 90 : r == Surface.ROTATION_180 ? 180 : r == Surface.ROTATION_270 ? 270 : 0;
    }

    private static Size bestJpeg(Size[] sizes) {
        if (sizes == null || sizes.length == 0) return null;
        Size best = sizes[0];
        for (Size s : sizes) {
            long px = (long) s.getWidth() * s.getHeight();
            long bp = (long) best.getWidth() * best.getHeight();
            // cible ~ 3-4 MP : bon compromis mémoire / netteté sur téléphone d'entrée de gamme
            if (Math.abs(px - 4_000_000) < Math.abs(bp - 4_000_000)) best = s;
        }
        return best;
    }

    private static Bitmap downscale(Bitmap b, int max) {
        int m = Math.max(b.getWidth(), b.getHeight());
        if (m <= max) return b;
        float k = max / (float) m;
        return Bitmap.createScaledBitmap(b, (int) (b.getWidth() * k), (int) (b.getHeight() * k), true);
    }

    public void close() {
        try {
            if (device != null) device.close();
        } catch (Exception ignored) { }
        device = null;
        if (reader != null) reader.close();
        reader = null;
        if (thread != null) thread.quitSafely();
    }
}

package hsh.ou.zz.connect;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.Image;

import java.nio.ByteBuffer;

/** ImageReader 的一帧 -> 独立 Bitmap。截屏像素是 RGBA_8888，行距可能带填充。 */
public final class Capture {

    private Capture() {}

    /**
     * 把采集帧摆正到屏幕坐标系：尺寸本来就相等就原样返回；
     * 只有系统按转置给尺寸时才旋转 90°，免得识别在错位的坐标系里跑。
     */
    public static Bitmap fit(Bitmap b, int wantW, int wantH) {
        if (b == null || wantW <= 0 || wantH <= 0) return b;
        if (b.getWidth() == wantW && b.getHeight() == wantH) return b;
        if (b.getWidth() == wantH && b.getHeight() == wantW) {
            try {
                Matrix m = new Matrix();
                m.postRotate(90);
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != null && r != b) {
                    b.recycle();
                    return r;
                }
            } catch (Throwable ignored) {
            }
        }
        return b;
    }

    /**
     * 按「格点自身的宽高比」把采集帧摆正。
     *
     * <p>为什么不用屏幕尺寸判断：MuMu 旋转过程中 `getMetrics` 与 `getRealMetrics`
     * 可能同时返回 1920x1080，谁也证明不了当前朝向。但校准保存的四角坐标一定属于
     * 同一个坐标系——四角包围盒是竖的，帧就必须是竖的。
     */
    public static Bitmap fitToLattice(Bitmap b, float[] cx, float[] cy) {
        if (b == null || cx == null || cy == null || cx.length < 4 || cy.length < 4) return b;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            minX = Math.min(minX, cx[i]);
            maxX = Math.max(maxX, cx[i]);
            minY = Math.min(minY, cy[i]);
            maxY = Math.max(maxY, cy[i]);
        }
        boolean frameLandscape = b.getWidth() > b.getHeight();
        boolean latLandscape = (maxX - minX) > (maxY - minY);
        if (frameLandscape == latLandscape) return b;
        try {
            Matrix m = new Matrix();
            m.postRotate(90);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (r != null && r != b) {
                b.recycle();
                return r;
            }
        } catch (Throwable ignored) {
        }
        return b;
    }

    public static Bitmap copy(Image img) {
        try {
            Image.Plane plane = img.getPlanes()[0];
            ByteBuffer buf = plane.getBuffer();
            int rowStride = plane.getRowStride();
            int pixelStride = plane.getPixelStride();
            int w = img.getWidth(), h = img.getHeight();
            byte[] raw = new byte[buf.remaining()];
            buf.get(raw);
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) {
                int base = y * rowStride;
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int o = base + x * pixelStride;
                    if (o + 2 >= raw.length) break;
                    int r = raw[o] & 255, g = raw[o + 1] & 255, b = raw[o + 2] & 255;
                    px[row + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        } catch (Exception e) {
            return null;
        }
    }
}

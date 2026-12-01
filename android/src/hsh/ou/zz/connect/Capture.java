package hsh.ou.zz.connect;

import android.graphics.Bitmap;
import android.media.Image;

import java.nio.ByteBuffer;

/** ImageReader 的一帧 -> 独立 Bitmap。截屏像素是 RGBA_8888，行距可能带填充。 */
public final class Capture {

    private Capture() {}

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

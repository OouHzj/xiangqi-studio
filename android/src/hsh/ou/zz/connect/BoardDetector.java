package hsh.ou.zz.connect;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Collections;

/** Reuses the bundled ONNX Runtime session on the capture worker. */
final class BoardDetector implements AutoCloseable {
    private static final int SIZE = 640;
    private static final int PIXELS = SIZE * SIZE;
    private static final long[] SHAPE = {1, 3, SIZE, SIZE};
    private final OrtEnvironment environment;
    private final OrtSession session;
    private final Bitmap canvasBitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
    private final Canvas canvas = new Canvas(canvasBitmap);
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final int[] screen = new int[PIXELS];
    private final FloatBuffer input = ByteBuffer.allocateDirect(PIXELS * 3 * Float.BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();

    BoardDetector(Context context) throws IOException, OrtException {
        environment = OrtEnvironment.getEnvironment();
        try (InputStream stream = context.getAssets().open("vision/xiangqi-board.onnx");
             ByteArrayOutputStream model = new ByteArrayOutputStream(11 * 1024 * 1024);
             OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            byte[] tmp = new byte[64 * 1024];
            int count;
            while ((count = stream.read(tmp)) >= 0) model.write(tmp, 0, count);
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            session = environment.createSession(model.toByteArray(), options);
        }
    }

    VisionGrid.Position scan(Bitmap frame) throws OrtException {
        int width = frame.getWidth(), height = frame.getHeight();
        float scale = (float) SIZE / Math.max(width, height);
        int w = Math.round(width * scale), h = Math.round(height * scale);
        int x = (SIZE - w) / 2, y = (SIZE - h) / 2;
        canvas.drawColor(0xff727272);
        canvas.drawBitmap(frame, null, new RectF(x, y, x + w, y + h), paint);
        canvasBitmap.getPixels(screen, 0, SIZE, 0, 0, SIZE, SIZE);
        for (int i = 0; i < screen.length; i++) {
            int color = screen[i];
            input.put(i, ((color >>> 16) & 255) / 255f);
            input.put(i + PIXELS, ((color >>> 8) & 255) / 255f);
            input.put(i + 2 * PIXELS, (color & 255) / 255f);
        }
        try (OnnxTensor tensor = OnnxTensor.createTensor(environment, input, SHAPE);
             OrtSession.Result prediction = session.run(Collections.singletonMap("images", tensor))) {
            float[][][] boxes = (float[][][]) prediction.get(0).getValue();
            return VisionGrid.decode(boxes[0], scale, x, y, width, height);
        }
    }

    @Override public void close() throws OrtException {
        try {
            session.close();
        } finally {
            canvasBitmap.recycle();
        }
    }
}

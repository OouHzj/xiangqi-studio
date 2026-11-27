package hsh.ou.zz.connect;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import hsh.ou.zz.Board;
import hsh.ou.zz.Skin;
import hsh.ou.zz.ios.Theme;

/** 校准视图：把截图铺满，四个角可拖，实时画出格点阵与识别结果，用来对齐别的象棋 App 的棋盘。 */
public class Calib extends View {
    public interface Changed { void on(Lattice l); }

    private final Bitmap shot;
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint piece = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final Skin skin;
    private final int[] preview = new int[90];
    private Lattice lat;
    private int grabbed = -1;
    private int cursor = -1;
    private final float[] pt = new float[2];
    private final Paint cursorRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Changed changed;
    private boolean showRead;
    private final boolean fullScreen;

    public Calib(Context c, Bitmap shot, Skin skin, Lattice lat) {
        this(c, shot, skin, lat, false);
    }

    public Calib(Context c, Bitmap shot, Skin skin, Lattice lat, boolean fullScreen) {
        super(c);
        this.shot = shot;
        this.skin = skin;
        this.lat = lat;
        this.fullScreen = fullScreen;
        bmp.setFilterBitmap(true);
        grid.setColor(Theme.alpha(0xFF32D74B, 0.85f));
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(Theme.dp(c, 1f));
        edge.setColor(Theme.alpha(0xFF32D74B, 0.55f));
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Theme.dp(c, 1.5f));
        dot.setColor(0x9CFF9500);
        handle.setColor(0xFFFF3B30);
        handle.setStyle(Paint.Style.STROKE);
        handle.setStrokeWidth(Theme.dp(c, 2.5f));
        cursorRing.setColor(Theme.tint());
        cursorRing.setStyle(Paint.Style.STROKE);
        cursorRing.setStrokeWidth(Theme.dp(c, 3f));
    }

    /** 当前选中的交叉点，-1 表示没有。 */
    public int cursor() { return cursor; }

    /** 换一套四角（自动取角用），并重绘。 */
    public void setLattice(Lattice l) {
        if (l == null) return;
        for (int i = 0; i < 4; i++) { lat.cx[i] = l.cx[i]; lat.cy[i] = l.cy[i]; }
        invalidate();
    }

    public void setCursor(int idx) {
        cursor = (idx >= 0 && idx < 90) ? idx : -1;
        invalidate();
    }

    /** 跳到下一个有子的点。 */
    public int nextFilled() {
        for (int step = 1; step <= 90; step++) {
            int i = (cursor + step) % 90;
            if (preview[i] != 0) {
                cursor = i;
                invalidate();
                return i;
            }
        }
        return -1;
    }

    public int pieceAt(int idx) {
        return idx >= 0 && idx < 90 ? preview[idx] : 0;
    }

    public void setPieceAt(int idx, int piece) {
        if (idx < 0 || idx >= 90) return;
        preview[idx] = piece;
        invalidate();
    }

    public Lattice lattice() { return lat; }

    public Calib changed(Changed cb) { changed = cb; return this; }

    public void setPreview(int[] sq) {
        System.arraycopy(sq, 0, preview, 0, 90);
        showRead = true;
        invalidate();
    }

    /** 截图按宽度铺满，坐标全部换算到截图自己的像素空间。 */
    private float scale() {
        return (float) getWidth() / shot.getWidth();
    }

    @Override protected void onMeasure(int a, int b) {
        if (fullScreen) {
            // 悬浮层校准：铺满整屏，截图就是整屏，四角直接对应屏幕坐标。
            setMeasuredDimension(MeasureSpec.getSize(a), MeasureSpec.getSize(b));
            return;
        }
        int w = MeasureSpec.getSize(a);
        int h = shot == null ? w : (int) ((float) shot.getHeight() / shot.getWidth() * w);
        int cap = (int) (getResources().getDisplayMetrics().heightPixels * 0.56f);
        if (h > cap) {
            h = cap;
            w = (int) ((float) cap * shot.getWidth() / shot.getHeight());
        }
        setMeasuredDimension(w, h);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float s = scale();
        float r = Theme.dp(getContext(), 22f);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            grabbed = -1;
            float best = 1e9f;
            for (int i = 0; i < 4; i++) {
                float dx = e.getX() - lat.cx[i] * s, dy = e.getY() - lat.cy[i] * s;
                float d = dx * dx + dy * dy;
                if (d < best) {
                    best = d;
                    grabbed = i;
                }
            }
            if (best > r * r) {
                grabbed = -1;
                int near = nearestPoint(e.getX(), e.getY(), s);
                if (near >= 0) {
                    setCursor(near);
                    return true;
                }
            }
            return grabbed >= 0;
        }
        // ACTION_UP 也要落最后一点：否则 adb/手指最后一段位移会丢，四角会差几个像素。
        int act = e.getActionMasked();
        if ((act == MotionEvent.ACTION_MOVE || act == MotionEvent.ACTION_UP) && grabbed >= 0) {
            lat.cx[grabbed] = Math.max(0, e.getX() / s);
            lat.cy[grabbed] = Math.max(0, e.getY() / s);
            if (changed != null) changed.on(lat);
            invalidate();
            return true;
        }
        return super.onTouchEvent(e);
    }

    /** 屏幕坐标 -> 最近的交叉点（在容差内），否则 -1。 */
    private int nearestPoint(float px, float py, float s) {
        int best = -1;
        float bd = Float.MAX_VALUE;
        for (int i = 0; i < 90; i++) {
            lat.point(Board.rank(i), Board.file(i), pt);
            float dx = px - pt[0] * s, dy = py - pt[1] * s;
            float d = dx * dx + dy * dy;
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        float tol = lat.cell(5, 4) * s * 0.6f;
        return bd <= tol * tol ? best : -1;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (shot == null || shot.isRecycled()) return;
        float s = scale();
        src.set(0, 0, shot.getWidth(), shot.getHeight());
        dst.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(shot, src, dst, bmp);
        // 四角连线：3D 斜视棋盘不是矩形，先画梯形边框，拖角时能看出有没有对齐格点外沿。
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            canvas.drawLine(lat.cx[i] * s, lat.cy[i] * s,
                    lat.cx[j] * s, lat.cy[j] * s, edge);
        }
        for (int rank = 0; rank < 10; rank++) {
            for (int file = 0; file < 9; file++) {
                lat.point(rank, file, pt);
                canvas.drawCircle(pt[0] * s, pt[1] * s, Math.max(2f, lat.cell(rank, file) * s * 0.06f), dot);
            }
        }
        if (showRead && skin != null) {
            float d = lat.cell(5, 4) * lat.pieceSize;
            for (int i = 0; i < 90; i++) {
                if (preview[i] == 0) continue;
                Bitmap b = skin.bitmapFor(preview[i]);
                if (b == null) continue;
                lat.point(Board.rank(i), Board.file(i), pt);
                dst.set((pt[0] - d / 2f) * s, (pt[1] - d / 2f) * s,
                        (pt[0] + d / 2f) * s, (pt[1] + d / 2f) * s);
                canvas.drawBitmap(b, null, dst, piece);
            }
        }
        for (int i = 0; i < 4; i++) {
            float rr = Theme.dp(getContext(), 12f);
            canvas.drawCircle(lat.cx[i] * s, lat.cy[i] * s, rr, handle);
        }
        if (cursor >= 0) {
            float[] c = new float[2];
            lat.point(Board.rank(cursor), Board.file(cursor), c);
            canvas.drawCircle(c[0] * s, c[1] * s, lat.cell(5, 4) * s * 0.62f, cursorRing);
        }
    }
}

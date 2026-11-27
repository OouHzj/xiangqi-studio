package hsh.ou.zz;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** 顶栏/底栏图标按钮：直接用原包解出的线性图标，按下做缩放 + 变暗，松手弹簧回弹。 */
public final class Icons {

    private Icons() {}

    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    public static Bitmap get(Context c, String name) {
        Bitmap hit = CACHE.get(name);
        if (hit != null) return hit;
        Bitmap made = decode(c, "ui/" + name + ".png");
        CACHE.put(name, made);
        return made;
    }

    private static Bitmap decode(Context c, String path) {
        try {
            InputStream in = c.getAssets().open(path);
            Bitmap b = BitmapFactory.decodeStream(in);
            in.close();
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    /** 一个无边框图标按钮。tint 为 0 时保留原色（图标本身是黑色线稿）。 */
    public static final class Button extends View {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect src = new Rect();
        private final Rect dst = new Rect();
        private String name;
        private Runnable tap;
        private boolean down;
        private boolean on;
        private boolean sideIndicator;
        private float scale = 1f;
        private float target = 1f;
        private int tint = 0xFF1C1C1E;
        private int filterColor;
        private PorterDuffColorFilter filter;
        /** 矢量图标编号；-1 表示走 PNG。 */
        private int vec = -1;
        /** 允许调用方指定边长（dp），默认 36。导轨这种窄条里要用 20。 */
        private float sizeDp = 30f;   // 顶栏要塞下 8 个图标 + 引擎胶囊：36/32dp 都会溢出（第 536 轮）
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        { stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND); }

        public Button(Context c, int vecKind, int tint) {
            super(c);
            vec = vecKind;
            this.tint = tint;
            setClickable(true);
        }

        public Button(Context c, String icon, int tint) {
            super(c);
            name = icon;
            this.tint = tint;
            setClickable(true);
        }

        public Button size(float dp) { sizeDp = dp; requestLayout(); return this; }

        public Button icon(String n) {
            name = n;
            invalidate();
            return this;
        }

        public Button onClick(Runnable r) { tap = r; return this; }

        public Button active(boolean v) {
            on = v;
            invalidate();
            return this;
        }

        public boolean active() { return on; }

        public Button sideIndicator() {
            sideIndicator = true;
            invalidate();
            return this;
        }

        public Button tint(int c) {
            tint = c;
            invalidate();
            return this;
        }

        @Override protected void onMeasure(int a, int b) {
            int s = (int) hsh.ou.zz.ios.Theme.dp(getContext(), sizeDp);
            setMeasuredDimension(s, s);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            // 只是装饰用的图标必须放行触摸，否则父容器（导轨 cell）点不动（第 560 轮）
            if (!isClickable() || tap == null) return false;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                down = true;
                target = 0.82f;
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                down = false;
                target = 1f;
                if (a == MotionEvent.ACTION_UP && tap != null) {
                    hsh.ou.zz.ios.Haptics.selection(getContext());
                    tap.run();
                }
            }
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            scale += (target - scale) * 0.35f;
            if (Math.abs(target - scale) > 0.004f) postInvalidateOnAnimation();
            float w = getWidth(), h = getHeight();
            int col = on && !sideIndicator ? hsh.ou.zz.ios.Theme.tint() : tint;

            // 矢量图标：等宽描边 + 圆角端点（第 495 轮）。
            // 走这条路的原因是"把实心 PNG 挖空"会毁掉细笔画图标（第 494 轮的负结果）。
            if (vec >= 0) {
                stroke.setColor(col);
                stroke.setAlpha(down ? 140 : 255);
                stroke.setStrokeWidth(hsh.ou.zz.ios.Theme.dp(getContext(), 2f) * scale);
                Vec.draw(canvas, vec, w / 2f, h / 2f, Math.min(w, h) * 0.30f * scale,
                        Math.min(w, h) * 0.30f * scale, stroke);
                if (on && sideIndicator) {
                    canvas.drawLine(w * 0.38f, h * 0.91f, w * 0.62f, h * 0.91f, stroke);
                }
                return;
            }

            Bitmap b = name == null ? null : get(getContext(), name);
            if (b == null) return;
            float box = Math.min(w, h) * 0.52f * scale;
            src.set(0, 0, b.getWidth(), b.getHeight());
            dst.set((int) (w / 2f - box), (int) (h / 2f - box),
                    (int) (w / 2f + box), (int) (h / 2f + box));
            if (col != filterColor) {
                filterColor = col;
                filter = new PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN);
            }
            paint.setColorFilter(filter);
            paint.setAlpha(down ? 140 : 255);
            canvas.drawBitmap(b, src, dst, paint);
        }
    }
    /**
     * 矢量图标绘制：等宽描边 + 圆角端点，风格对齐参考实现的线性图标。
     *
     * <p>编号与 MainActivity 顶栏一一对应；坐标以中心 (cx,cy) 与半宽半高 (w,h) 为基准，
     * 所以同一套路径在任何尺寸下都不会糊。走这条路的原因是：把实心 PNG "挖空"会毁掉细笔画图标
     * （第 494 轮的负结果，见 lessons 第 18 条）。
     */
    static final class Vec {
        private Vec() {}

        static void draw(Canvas c, int kind, float cx, float cy, float w, float h, Paint p) {
        if (kind == 11) {   // 复制：两张错位的"纸"（第 1059 轮新增，避开 9=齿轮）
            float s1 = 0.58f, off = 0.30f;
            c.drawRect(cx - w * (s1 + off), cy - h * (s1 + off),
                    cx + w * (s1 - off), cy + h * (s1 - off), p);
            c.drawRect(cx - w * (s1 - off), cy - h * (s1 - off),
                    cx + w * (s1 + off), cy + h * (s1 + off), p);
            return;
        }
        if (kind == 12) {   // 筛选：漏斗
            c.drawLine(cx - w * 0.95f, cy - h * 0.75f, cx + w * 0.95f, cy - h * 0.75f, p);
            c.drawLine(cx - w * 0.95f, cy - h * 0.75f, cx - w * 0.18f, cy + h * 0.05f, p);
            c.drawLine(cx + w * 0.95f, cy - h * 0.75f, cx + w * 0.18f, cy + h * 0.05f, p);
            c.drawLine(cx - w * 0.18f, cy + h * 0.05f, cx - w * 0.18f, cy + h * 0.85f, p);
            c.drawLine(cx + w * 0.18f, cy + h * 0.05f, cx + w * 0.18f, cy + h * 0.85f, p);
            c.drawLine(cx - w * 0.18f, cy + h * 0.85f, cx + w * 0.18f, cy + h * 0.85f, p);
            return;
        }
        if (kind == 9) {   // 齿轮（设置）：绕开 switch，避免动到已验证的 9 个图标
            float r = Math.min(w, h) * 0.60f;
            c.drawCircle(cx, cy, r, p);
            c.drawCircle(cx, cy, r * 0.42f, p);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI / 4 * i;
                float x0 = cx + (float) Math.cos(a) * r;
                float y0 = cy + (float) Math.sin(a) * r;
                float x1 = cx + (float) Math.cos(a) * (r * 1.36f);
                float y1 = cy + (float) Math.sin(a) * (r * 1.36f);
                c.drawLine(x0, y0, x1, y1, p);
            }
            return;
        }
            switch (kind) {
                case 0: {
                    float x0 = cx - w, x1 = cx + w;
                    for (int i = -1; i <= 1; i++) {
                        float y = cy + i * h * 0.55f;
                        c.drawLine(x0, y, x1, y, p);
                    }
                    break;
                }
                case 1: {
                    float l = cx - w * 0.75f, r = cx + w * 0.55f;
                    float t = cy - h, b = cy + h;
                    c.drawRoundRect(l, t, r, b, h * 0.18f, h * 0.18f, p);
                    c.drawLine(cx + w * 0.55f, cy - h * 0.10f, cx + w * 0.95f, cy - h * 0.10f, p);
                    c.drawLine(cx + w * 0.75f, cy - h * 0.35f, cx + w * 0.75f, cy + h * 0.15f, p);
                    break;
                }
                case 2: {
                    c.drawLine(cx - w * 0.55f, cy - h * 0.8f, cx + w * 0.6f, cy, p);
                    c.drawLine(cx + w * 0.6f, cy, cx - w * 0.55f, cy + h * 0.8f, p);
                    c.drawLine(cx - w * 0.55f, cy - h * 0.8f, cx - w * 0.55f, cy + h * 0.8f, p);
                    break;
                }
                case 3: {
                    c.drawLine(cx + w * 0.55f, cy - h * 0.8f, cx - w * 0.6f, cy, p);
                    c.drawLine(cx - w * 0.6f, cy, cx + w * 0.55f, cy + h * 0.8f, p);
                    c.drawLine(cx + w * 0.55f, cy - h * 0.8f, cx + w * 0.55f, cy + h * 0.8f, p);
                    break;
                }
                case 4: {
                    float r = Math.min(w, h) * 0.62f;
                    c.drawCircle(cx - w * 0.12f, cy - h * 0.12f, r, p);
                    c.drawLine(cx - w * 0.12f + r * 0.72f, cy - h * 0.12f + r * 0.72f,
                            cx + w * 0.92f, cy + h * 0.92f, p);
                    break;
                }
                case 5: {
                    c.drawLine(cx + w * 0.15f, cy - h, cx - w * 0.55f, cy + h * 0.06f, p);
                    c.drawLine(cx - w * 0.55f, cy + h * 0.06f, cx - w * 0.02f, cy + h * 0.06f, p);
                    c.drawLine(cx - w * 0.02f, cy + h * 0.06f, cx - w * 0.20f, cy + h, p);
                    c.drawLine(cx - w * 0.20f, cy + h, cx + w * 0.52f, cy - h * 0.10f, p);
                    c.drawLine(cx + w * 0.52f, cy - h * 0.10f, cx + w * 0.02f, cy - h * 0.10f, p);
                    c.drawLine(cx + w * 0.02f, cy - h * 0.10f, cx + w * 0.15f, cy - h, p);
                    break;
                }
                case 6: {
                    float r = Math.min(w, h) * 0.82f;
                    c.drawCircle(cx, cy, r, p);
                    c.drawLine(cx, cy - r * 0.55f, cx, cy, p);
                    c.drawLine(cx, cy, cx + r * 0.45f, cy + r * 0.2f, p);
                    break;
                }
                case 7: {
                    c.drawArc(cx - w * 0.85f, cy - h * 0.85f, cx + w * 0.35f, cy + h * 0.35f,
                            200f, 120f, false, p);
                    c.drawArc(cx - w * 0.35f, cy - h * 0.35f, cx + w * 0.85f, cy + h * 0.85f,
                            20f, 120f, false, p);
                    c.drawLine(cx + w * 0.35f, cy - h * 0.70f, cx + w * 0.62f, cy - h * 0.30f, p);
                    c.drawLine(cx - w * 0.35f, cy + h * 0.70f, cx - w * 0.62f, cy + h * 0.30f, p);
                    break;
                }
                case 8: {
                    c.drawArc(cx - w, cy - h * 0.75f, cx + w, cy + h * 0.75f, 200f, 140f, false, p);
                    c.drawArc(cx - w, cy - h * 0.75f, cx + w, cy + h * 0.75f, 20f, 140f, false, p);
                    c.drawCircle(cx, cy, Math.min(w, h) * 0.30f, p);
                    break;
                }
                case 9: {
                    // 复制：两张错位的"纸"（第 1059 轮重画——旧版两个大框几乎重合，缩小后像齿轮）
                    float s1 = 0.60f, off = 0.30f;
                    c.drawRect(cx - w * (s1 + off), cy - h * (s1 + off),
                            cx + w * (s1 - off), cy + h * (s1 - off), p);
                    c.drawRect(cx - w * (s1 - off), cy - h * (s1 - off),
                            cx + w * (s1 + off), cy + h * (s1 + off), p);
                    break;
                }
                case 10: {
                    // 显示器：外框 + 底座
                    c.drawRect(cx - w * 0.95f, cy - h * 0.80f, cx + w * 0.95f, cy + h * 0.35f, p);
                    c.drawLine(cx, cy + h * 0.35f, cx, cy + h * 0.80f, p);
                    c.drawLine(cx - w * 0.55f, cy + h * 0.85f, cx + w * 0.55f, cy + h * 0.85f, p);
                    break;
                }
                case 13: {
                    // Pencil and a short baseline for position editing.
                    float x0 = cx - w * 0.82f, y0 = cy + h * 0.56f;
                    float x1 = cx + w * 0.38f, y1 = cy - h * 0.64f;
                    float x2 = cx + w * 0.82f, y2 = cy - h * 0.20f;
                    float x3 = cx - w * 0.38f, y3 = cy + h;
                    c.drawLine(x0, y0, x1, y1, p);
                    c.drawLine(x1, y1, x2, y2, p);
                    c.drawLine(x2, y2, x3, y3, p);
                    c.drawLine(x3, y3, cx - w * 0.9f, cy + h, p);
                    c.drawLine(cx - w * 0.9f, cy + h, x0, y0, p);
                    c.drawLine(cx + w * 0.05f, cy + h, cx + w * 0.88f, cy + h, p);
                    break;
                }
                default:
                    break;
            }
        }
    }
}

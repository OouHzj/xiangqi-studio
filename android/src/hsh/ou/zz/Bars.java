package hsh.ou.zz;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import hsh.ou.zz.ios.Haptics;
import hsh.ou.zz.ios.Theme;

/** 分析相关的三个自绘条：评估条、胜率条、编辑模式棋子抽屉。 */
public final class Bars {

    private Bars() {}

    /** 评分曲线：横轴着法步数，纵轴红方视角分数（刻度范围 ±150cp）。 */
    public static final class Curve extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** 第 1134 轮：纵轴刻度（对齐 Pro 实机分析面板的 150/100/50/0/-50/-100）。 */
        private final Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint zero = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int[] series = new int[0];
        private int measured;
        private int onlyPly;
        private int highlight = -1;
        private int blunder = -1;
        private OnPick pick;

        /** 第 1134 轮：把 cp 夹到 ±150（与纵轴刻度同一把尺）。 */
        private static float clampCp(int cp) {
            return Math.max(-150f, Math.min(150f, cp));
        }

        /** 用户点了曲线上的某一步。 */
        public interface OnPick {
            void onPick(int ply);
        }

        public void setOnPick(OnPick p) {
            pick = p;
        }

        public Curve(Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Theme.dp(c, 1.6f));
            line.setStrokeCap(Paint.Cap.ROUND);
            zero.setStrokeWidth(Math.max(1f, Theme.dp(c, 0.8f)));
            axis.setTextSize(Theme.sp(c, Theme.FONT_CAPTION) * 0.86f);
            axis.setTextAlign(Paint.Align.LEFT);
        }

        public void setSeries(int[] values, int highlightIndex) {
            setSeries(values, highlightIndex, -1);
        }

        public void setSeries(int[] values, int highlightIndex, int blunderIndex) {
            series = values == null ? new int[0] : values;
            measured = 0;
            for (int i = 0; i < series.length; i++) {
                if (series[i] == Trend.MISSING) continue;
                onlyPly = i;
                measured++;
            }
            String summary = measured == 0 ? "暂无分析分数" : "已评分 " + measured + " 个局面";
            if (measured == 1) summary += "，第 " + onlyPly + " 步评分 " + series[onlyPly];
            setContentDescription("评分曲线，" + summary);
            highlight = highlightIndex;
            blunder = blunderIndex;
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP && pick != null && series.length > 0) {
                float pad = Theme.dp(getContext(), 4f);
                float usable = Math.max(1f, getWidth() - 2 * pad);
                float t = (e.getX() - pad) / usable;
                int idx = Math.round(t * Math.max(1, series.length - 1));
                idx = Math.max(0, Math.min(series.length - 1, idx));
                pick.onPick(idx);
                return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float pad = Theme.dp(getContext(), 4f);
            bg.setColor(Theme.dark ? 0xFF1C1C1E : 0xFFFFFFFF);
            canvas.drawRect(0, 0, w, h, bg);
            float mid = h / 2f;
            zero.setColor(Theme.dark ? 0xFF3A3A3C : 0xFFE0E0E5);
            canvas.drawLine(pad, mid, w - pad, mid, zero);
            // 纵轴刻度（0 线已在上面画过）
            axis.setColor(Theme.tertiaryLabel());
            float half = h / 2f - pad;
            int[] ticks = {100, 0, -100};   // 面板高度有限，只留三档刻度（Pro 面板更高才放六档）
            for (int t : ticks) {
                float yy = mid - clampCp(t) / 150f * half;
                canvas.drawText(String.valueOf(t), pad + 2f, yy - 2f, axis);
            }
            if (measured == 0) {
                zero.setColor(Theme.secondaryLabel());
                zero.setTextSize(Theme.sp(getContext(), Theme.FONT_CAPTION));
                zero.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("暂无分析分数", w / 2f, mid - pad * 3f, zero);
                canvas.drawText("开启分析后显示局势走势", w / 2f, mid + pad * 6f, zero);
                return;
            }
            float span = Math.max(1, series.length - 1);
            float px = pad, py = 0;
            for (int i = 0; i < series.length; i++) {
                if (series[i] == Trend.MISSING) continue;
                float x = pad + (w - 2 * pad) * i / span;
                float v = clampCp(series[i]) / 150f;
                float y = mid - v * (h / 2f - pad);
                if (i > 0 && series[i - 1] != Trend.MISSING) {
                    line.setColor(series[i] >= 0 ? 0xFFD94A3D : 0xFF3C3C43);
                    canvas.drawLine(px, py, x, y, line);
                }
                if ((i == 0 || series[i - 1] == Trend.MISSING)
                        && (i + 1 == series.length || series[i + 1] == Trend.MISSING)) {
                    zero.setColor(Theme.tint());
                    canvas.drawCircle(x, y, Theme.dp(getContext(), 2.6f), zero);
                }
                px = x;
                py = y;
            }
            if (measured == 1) {
                zero.setColor(Theme.secondaryLabel());
                zero.setTextSize(Theme.sp(getContext(), Theme.FONT_CAPTION));
                zero.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(String.format(java.util.Locale.US, "第 %d 步  %+d", onlyPly, series[onlyPly]),
                        w / 2f, mid + pad * 6f, zero);
            }
            if (blunder >= 0 && blunder < series.length && series[blunder] != Trend.MISSING) {
                float x = pad + (w - 2 * pad) * blunder / span;
                float v = clampCp(series[blunder]) / 150f;
                float y = mid - v * (h / 2f - pad);
                zero.setColor(0xFFF0A020);
                float r = Theme.dp(getContext(), 3.2f);
                android.graphics.Path tri = new android.graphics.Path();
                tri.moveTo(x, y - r);
                tri.lineTo(x - r, y - r * 2.2f);
                tri.lineTo(x + r, y - r * 2.2f);
                tri.close();
                canvas.drawPath(tri, zero);
            }
            if (highlight >= 0 && highlight < series.length && series[highlight] != Trend.MISSING) {
                float x = pad + (w - 2 * pad) * highlight / span;
                float v = clampCp(series[highlight]) / 150f;
                float y = mid - v * (h / 2f - pad);
                zero.setColor(0xFF0A84FF);
                canvas.drawCircle(x, y, Theme.dp(getContext(), 2.6f), zero);
            }
        }
    }

    /** 竖直评估条：上黑下红，分界随分数滑动（滑动本身也是缓动）。 */
    public static final class Analyse extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float ratio = 0.5f;
        private float shown = 0.5f;
        private String label = "--";

        public Analyse(Context c) {
            super(c);
            text.setTextSize(Theme.sp(c, Theme.FONT_CAPTION));
            text.setTextAlign(Paint.Align.CENTER);
            text.setFakeBoldText(true);
        }

        /** cp 是红方视角的兵值百分数（100 = 一兵）。 */
        public void setScore(int cp, boolean mate, int mateIn) {
            float v = mate ? (cp > 0 ? 900f : -900f) : cp;
            ratio = Math.max(0.03f, Math.min(0.97f,
                    0.5f + (float) Math.tanh(v / 900.0) * 0.47f));
            label = mate ? ((cp > 0 ? "" : "-") + Math.abs(mateIn) + "步杀")
                    : (cp >= 0 ? "+" : "") + String.format("%.2f", cp / 100f);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float pad = Theme.dp(getContext(), 3f);
            shown += (ratio - shown) * 0.22f;
            r.set(pad, pad, w - pad, h - pad);
            fill.setColor(Theme.dark ? 0xFF3A3A3C : 0xFFE5E5EA);
            canvas.drawRoundRect(r, pad, pad, fill);
            float split = r.bottom - r.height() * shown;
            r.set(pad, pad, w - pad, split);
            fill.setColor(0xFF2C2C2E);
            canvas.drawRoundRect(r, pad, pad, fill);
            r.set(pad, split, w - pad, h - pad);
            fill.setColor(0xFFD94A3D);
            canvas.drawRoundRect(r, pad, pad, fill);
            text.setColor(shown > 0.55f ? 0xFFFFFFFF : 0xFF1C1C1E);
            canvas.drawText(label, w / 2f,
                    shown > 0.55f ? split + Theme.dp(getContext(), 14f)
                            : split - Theme.dp(getContext(), 5f), text);
            if (Math.abs(ratio - shown) > 0.002f) postInvalidateOnAnimation();
        }
    }

    /** 胜率条：红 / 和 / 黑 三段。 */
    public static final class Rate extends View {
        private final Paint red = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mid = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float redPct = 33f;
        private float drawPct = 34f;

        public Rate(Context c) {
            super(c);
            red.setColor(0xFFD94A3D);
            mid.setColor(Theme.dark ? 0xFF48484A : 0xFFC7C7CC);
            black.setColor(0xFF2C2C2E);
        }

        public void setRate(float rate) {
            redPct = Math.max(0f, Math.min(100f, rate));
            invalidate();
        }

        @Override protected void onMeasure(int a, int b) {
            setMeasuredDimension(MeasureSpec.getSize(a), (int) Theme.dp(getContext(), 8f));
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float rad = h / 2f;
            float rw = w * redPct / 100f;
            float dw = (w - rw) * drawPct / 100f;
            r.set(0, 0, rw, h);
            canvas.drawRoundRect(r, rad, rad, red);
            r.set(rw, 0, rw + dw, h);
            canvas.drawRect(r, mid);
            r.set(rw + dw, 0, w, h);
            canvas.drawRoundRect(r, rad, rad, black);
        }
    }

    /** 编辑模式的棋子抽屉：14 种子 + 橡皮。 */
    public static final class ChessPalette extends View {
        public interface Pick { void onPick(int piece); }

        private static final int[] CODES = {
                Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P,
                -Board.R, -Board.N, -Board.B, -Board.A, -Board.K, -Board.C, -Board.P, 0
        };

        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final List<int[]> slots = new ArrayList<>();
        private Pick pick;
        private Skin skin;
        private int pressed = -1;

        public ChessPalette(Context c) {
            super(c);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Theme.dp(c, 1.5f));
            edge.setColor(Theme.tint());
            slotBg.setColor(Theme.dark ? 0xFF3A3A3C : 0xFFE5E5EA);
        }

        public ChessPalette skin(Skin s) { skin = s; invalidate(); return this; }

        public ChessPalette pick(Pick p) { pick = p; return this; }

        @Override protected void onMeasure(int a, int b) {
            setMeasuredDimension(MeasureSpec.getSize(a), (int) Theme.dp(getContext(), 56f));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int idx = -1;
            for (int i = 0; i < slots.size(); i++) {
                int[] s = slots.get(i);
                if (e.getX() >= s[0] && e.getX() <= s[2] && e.getY() >= s[1] && e.getY() <= s[3]) {
                    idx = i;
                    break;
                }
            }
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                pressed = idx;
                invalidate();
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                if (idx >= 0 && idx == pressed && pick != null) {
                    Haptics.selection(getContext());
                    pick.onPick(CODES[idx]);
                }
                pressed = -1;
                invalidate();
                return true;
            }
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            slots.clear();
            if (skin == null) return;
            float w = getWidth(), h = getHeight();
            float cell = h - Theme.dp(getContext(), 10f);
            float x = Theme.dp(getContext(), 6f);
            float y = Theme.dp(getContext(), 5f);
            for (int code : CODES) {
                Bitmap b = skin.bitmapFor(code);
                r.set(x, y, x + cell, y + cell);
                if (b != null) canvas.drawBitmap(b, null, r, bmp);
                else canvas.drawRoundRect(r, Theme.dp(getContext(), 6f),
                        Theme.dp(getContext(), 6f), slotBg);
                slots.add(new int[]{(int) x, (int) y, (int) (x + cell), (int) (y + cell)});
                x += cell + Theme.dp(getContext(), 4f);
                if (x + cell > w) break;
            }
            if (pressed >= 0 && pressed < slots.size()) {
                int[] p = slots.get(pressed);
                r.set(p[0] - 2f, p[1] - 2f, p[2] + 2f, p[3] + 2f);
                canvas.drawRoundRect(r, Theme.dp(getContext(), 6f),
                        Theme.dp(getContext(), 6f), edge);
            }
        }

        private final Paint slotBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    }
}

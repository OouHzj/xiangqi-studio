package hsh.ou.zz.ios;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** UIKit 风格的分组列表组件集：圆角卡片、行、开关、按钮。全部 Canvas 自绘，不依赖 support 库。 */
public final class Kit {

    private Kit() {}

    /** 圆角卡片容器，子 View 一起被裁。 */
    public static final class Card extends FrameLayout {
        private final float rad;
        private final Path clip = new Path();
        private final RectF box = new RectF();
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);

        public Card(Context c) {
            super(c);
            rad = Theme.dp(c, Theme.RADIUS_CARD);
            bg.setColor(Theme.card());
            setClipToOutline(false);
        }

        public Card tint(int color) { bg.setColor(color); invalidate(); return this; }

        @Override public void draw(Canvas canvas) {
            box.set(0, 0, getWidth(), getHeight());
            clip.reset();
            clip.addRoundRect(box, rad, rad, Path.Direction.CW);
            int s = canvas.save();
            canvas.clipPath(clip);
            canvas.drawRoundRect(box, rad, rad, bg);
            super.draw(canvas);
            canvas.restoreToCount(s);
        }
    }

    public static final class Switch2 extends View {
        public interface Toggle { void onToggle(boolean want); }

        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float w0, h0;
        private float pos;
        private boolean on;
        private boolean enabled = true;
        private Toggle toggle;
        private ValueAnimator runner;

        public Switch2(Context c) {
            super(c);
            w0 = Theme.dp(c, 51f);
            h0 = Theme.dp(c, 31f);
            knob.setColor(0xFFFFFFFF);
            knob.setShadowLayer(Theme.dp(c, 3f), 0f, Theme.dp(c, 1f), Theme.alpha(0xFF000000, 0.25f));
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        public Switch2 toggle(Toggle t) { toggle = t; return this; }

        public boolean isOn() { return on; }

        public void setOn(boolean v) { setOn(v, false); }

        public void setOn(boolean v, boolean animate) {
            if (on == v) return;
            on = v;
            if (runner != null) runner.cancel();
            if (!animate) { pos = v ? 1f : 0f; invalidate(); return; }
            float from = pos;
            runner = ValueAnimator.ofFloat(0f, 1f);
            runner.setDuration(Spring.durationMs(0.32f, 1.0f));
            runner.setInterpolator(Spring.of(0.32f, 1.0f));
            runner.addUpdateListener(a -> {
                pos = from + ((v ? 1f : 0f) - from) * (float) a.getAnimatedValue();
                invalidate();
            });
            runner.start();
        }

        @Override protected void onMeasure(int a, int b) {
            setMeasuredDimension((int) w0, (int) h0);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!enabled) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                boolean want = !on;
                if (toggle != null) toggle.onToggle(want);
                setOn(want, true);
                Haptics.selection(getContext());
                return true;
            }
            return super.onTouchEvent(e) || true;
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = w0, h = h0;
            track.setColor(mix(Theme.dark ? 0xFF39393D : 0xFFE9E9EA, Theme.tint(), pos));
            canvas.drawRoundRect(0, 0, w, h, h / 2f, h / 2f, track);
            float d = h - Theme.dp(getContext(), 6f);
            float x = Theme.dp(getContext(), 3f) + (w - d - Theme.dp(getContext(), 6f)) * pos;
            canvas.drawCircle(x + d / 2f, h / 2f, d / 2f, knob);
        }

        private static int mix(int a, int b, float t) {
            return Theme.blend(a, b, t);
        }
    }

    /** 一行：标题 + 可选副标题/取值 + 可选尾件（箭头、开关、勾选、自定义 View）。 */
    public static final class Row extends LinearLayout {
        public static final int NONE = 0, CHEVRON = 1, SWITCH = 2, CHECK = 3, VIEW = 4;
        private final TextView title;
        private final TextView value;
        private final Paint sep = new Paint();
        private final Paint chevron = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;
        private final View accessory;
        private final float inset;
        private boolean showSep = true;
        private Runnable tap;
        private boolean pressed;
        private final Paint press = new Paint();
        private final float rad;

        public Row(Context c, String t, int accessoryKind, View custom) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            inset = Theme.dp(c, Theme.GUTTER);
            rad = Theme.dp(c, Theme.RADIUS_CARD);
            setMinimumHeight((int) Theme.dp(c, Theme.ROW_HEIGHT));
            title = new TextView(c);
            title.setText(t);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_BODY);
            title.setTextColor(Theme.tint());
            title.setSingleLine(true);
            LayoutParams tl = new LayoutParams(0, -2, 1f);
            tl.leftMargin = (int) inset;
            tl.rightMargin = (int) inset;
            addView(title, tl);
            kind = accessoryKind;
            accessory = custom;
            if (kind == SWITCH && custom instanceof Switch2) {
                addView(custom, new LayoutParams(-2, -2));
            } else if (kind == VIEW && custom != null) {
                LayoutParams vl = new LayoutParams(-2, -2);
                vl.rightMargin = (int) inset;
                addView(custom, vl);
            }
            value = new TextView(c);
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_BODY);
            value.setTextColor(Theme.secondaryLabel());
            value.setSingleLine(true);
            if (kind == CHEVRON || kind == NONE || kind == CHECK) {
                LayoutParams vl = new LayoutParams(-2, -2);
                // 箭头是自己画的，得给它让出位置，否则数值尾字会被压住
                vl.rightMargin = (int) (kind == CHEVRON ? inset * 1.35f : inset / 3f);
                addView(value, vl);
            }
            sep.setColor(Theme.separator());
            chevron.setColor(Theme.tertiaryLabel());
            chevron.setStyle(Paint.Style.STROKE);
            chevron.setStrokeWidth(Theme.dp(c, 2f));
            chevron.setStrokeCap(Paint.Cap.ROUND);
            press.setColor(Theme.cardPressed());
        }

        public Row accent(int color) { title.setTextColor(color); return this; }

        public Row value(String s) { value.setText(s == null ? "" : s); invalidate(); return this; }

        public Row tinted() { title.setTextColor(Theme.tint()); return this; }

        public Row separator(boolean show) { showSep = show; invalidate(); return this; }

        /**
         * 允许换行：标题与取值都不再单行截断，行高随内容增长。
         * 长说明（如「连续=边下边评…」）在 14dp 缩进 + 40dp 行高下会被切掉半个括号（第 543 轮）。
         */
        public Row wrap() {
            title.setSingleLine(false);
            value.setSingleLine(false);
            value.setPadding(0, (int) Theme.dp(getContext(), 8f), 0, (int) Theme.dp(getContext(), 8f));
            setMinimumHeight(0);
            return this;
        }

        public Row onClick(Runnable r) {
            tap = r;
            setClickable(r != null);
            return this;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (tap == null) return super.onTouchEvent(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { pressed = true; invalidate(); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                pressed = false;
                invalidate();
                if (a == MotionEvent.ACTION_UP) {
                    Haptics.impact(getContext());
                    tap.run();
                }
            }
            return true;
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (pressed) {
                canvas.save();
                Path p = new Path();
                p.addRoundRect(new RectF(0, 0, w, h), rad, rad, Path.Direction.CW);
                canvas.clipPath(p);
                canvas.drawRect(0, 0, w, h, press);
                canvas.restore();
            }
            super.dispatchDraw(canvas);
            if (kind == CHEVRON) {
                float cx = w - inset * 0.72f, cy = h / 2f, s = Theme.dp(getContext(), 5f);
                canvas.drawLine(cx - s, cy - s * 1.5f, cx + s * 0.4f, cy, chevron);
                canvas.drawLine(cx + s * 0.4f, cy, cx - s, cy + s * 1.5f, chevron);
            } else if (kind == CHECK) {
                float cx = w - inset * 0.8f, cy = h / 2f, s = Theme.dp(getContext(), 5f);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(Theme.tint());
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Theme.dp(getContext(), 2.2f));
                p.setStrokeCap(Paint.Cap.ROUND);
                canvas.drawLine(cx - s * 1.4f, cy, cx - s * 0.3f, cy + s, p);
                canvas.drawLine(cx - s * 0.3f, cy + s, cx + s * 1.4f, cy - s, p);
            }
            if (showSep) {
                canvas.drawRect(inset, h - Theme.dp(getContext(), 1f), w, h, sep);   // 参考是 1dp
            }
        }
    }

    /** 分组：标题 + 若干卡片 + 页脚说明。 */
    public static final class Group extends LinearLayout {
        private final LinearLayout body;

        public Group(Context c, String header, String footer) {
            super(c);
            setOrientation(VERTICAL);
            float g = Theme.dp(c, Theme.GUTTER);
            setPadding((int) g, 0, (int) g, 0);
            if (header != null && header.length() > 0) {
                TextView h = new TextView(c);
                h.setText(header.toUpperCase());
                h.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                h.setTextColor(Theme.secondaryLabel());
                h.setPadding((int) Theme.dp(c, 8f), (int) Theme.dp(c, 18f),
                        (int) Theme.dp(c, 8f), (int) Theme.dp(c, 6f));
                addView(h, lp(-1, -2));
            }
            Card card = new Card(c);
            body = new LinearLayout(c);
            body.setOrientation(VERTICAL);
            card.addView(body, lp(-1, -2));
            LayoutParams cl = lp(-1, -2);
            cl.bottomMargin = (int) Theme.dp(c, 8f);
            addView(card, cl);
            if (footer != null && footer.length() > 0) {
                TextView f = new TextView(c);
                f.setText(footer);
                f.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                f.setTextColor(Theme.secondaryLabel());
                f.setPadding((int) Theme.dp(c, 8f), 0, (int) Theme.dp(c, 8f),
                        (int) Theme.dp(c, 10f));
                addView(f, lp(-1, -2));
            }
        }

        public Group add(Row row) {
            body.addView(row, lp(-1, (int) Theme.dp(getContext(), Theme.ROW_HEIGHT)));
            return this;
        }

        public List<Row> rows() {
            List<Row> out = new ArrayList<>();
            for (int i = 0; i < body.getChildCount(); i++) {
                View v = body.getChildAt(i);
                if (v instanceof Row) out.add((Row) v);
            }
            return out;
        }

        private static LayoutParams lp(int w, int h) {
            return new LayoutParams(w, h);
        }
    }

    /** 按钮：filled / tinted / gray 三种，按下缩小、松手弹簧回弹。 */
    public static final class Button extends TextView {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final float rad;
        private int baseColor;
        private Runnable tap;
        private boolean pressed;

        public Button(Context c, String text, int style) {
            super(c);
            setText(text);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_HEADLINE);
            setGravity(Gravity.CENTER);
            rad = Theme.dp(c, Theme.RADIUS_BUTTON);
            float h = Theme.dp(c, 50f);
            setMinimumHeight((int) h);
            setPadding((int) Theme.dp(c, 16f), 0, (int) Theme.dp(c, 16f), 0);
            baseColor = style == FILLED ? Theme.tint()
                    : style == GRAY ? (Theme.dark ? 0xFF39393D : 0xFFE9E9EA) : 0x00000000;
            if (style == TINTED) {
                setTextColor(Theme.tint());
                getPaint().setFakeBoldText(true);
            } else {
                setTextColor(style == FILLED ? 0xFFFFFFFF : Theme.label());
                getPaint().setFakeBoldText(true);
            }
            setClickable(true);
        }

        public static final int FILLED = 0, TINTED = 1, GRAY = 2;

        public Button onClick(Runnable r) { tap = r; return this; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { pressed = true; scale(0.965f); }
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                pressed = false;
                animate().scaleX(1f).scaleY(1f).setDuration(320)
                        .setInterpolator(Spring.of(0.34f, 0.72f)).start();
                if (a == MotionEvent.ACTION_UP && tap != null) {
                    Haptics.impact(getContext());
                    tap.run();
                }
            }
            return true;
        }

        private void scale(float s) { setScaleX(s); setScaleY(s); }

        @Override protected void onDraw(Canvas canvas) {
            if (baseColor != 0x00000000) {
                box.set(0, 0, getWidth(), getHeight());
                bg.setColor(pressed ? Theme.blend(baseColor, 0xFF000000, 0.12f) : baseColor);
                canvas.drawRoundRect(box, rad, rad, bg);
            }
            super.onDraw(canvas);
        }
    }
}

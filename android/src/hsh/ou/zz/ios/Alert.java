package hsh.ou.zz.ios;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** UIAlertController 的两种形态：居中 alert（14pt 圆角、发丝分隔线、按钮加粗）与底部 actionSheet。 */
public final class Alert {

    private Alert() {}

    public static final class Action {
        public final String text;
        public final Runnable run;
        public final int color;
        public final boolean bold;

        public Action(String text, Runnable run) { this(text, run, Theme.tint(), true); }

        public Action(String text, Runnable run, int color, boolean bold) {
            this.text = text;
            this.run = run;
            this.color = color;
            this.bold = bold;
        }
    }

    public static Dialog alert(Context c, String title, String message, List<Action> actions) {
        return build(c, title, message, actions, false);
    }

    public static Dialog sheet(Context c, String title, String message, List<Action> actions) {
        return build(c, title, message, actions, true);
    }

    public static Dialog ok(Context c, String title, String message) {
        List<Action> a = new ArrayList<>();
        a.add(new Action("好", null));
        return alert(c, title, message, a);
    }

    public static Action destructive(String text, Runnable r) {
        return new Action(text, r, Theme.red(), true);
    }

    public static Action cancel(String text, Runnable r) {
        return new Action(text, r, Theme.tint(), false);
    }

    private static Dialog build(Context c, String title, String message,
                                List<Action> actions, boolean bottom) {
        final Dialog d = new Dialog(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        Panel panel = new Panel(c, bottom);
        panel.setOrientation(LinearLayout.VERTICAL);

        if (title != null || message != null) {
            LinearLayout head = new LinearLayout(c);
            head.setOrientation(LinearLayout.VERTICAL);
            head.setGravity(Gravity.CENTER_HORIZONTAL);
            int pad = (int) Theme.dp(c, 20f);
            head.setPadding(pad, pad, pad, message != null ? pad / 2 : pad);
            if (title != null) {
                TextView t = new TextView(c);
                t.setText(title);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_TITLE3);
                t.getPaint().setFakeBoldText(true);
                t.setTextColor(Theme.label());
                t.setGravity(Gravity.CENTER);
                head.addView(t, new LinearLayout.LayoutParams(-1, -2));
            }
            if (message != null) {
                TextView m = new TextView(c);
                m.setText(message);
                m.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
                m.setTextColor(Theme.secondaryLabel());
                m.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
                ml.topMargin = (int) Theme.dp(c, 6f);
                head.addView(m, ml);
            }
            panel.addView(head, new LinearLayout.LayoutParams(-1, -2));
        }

        int n = Math.max(1, actions.size());
        boolean sideBySide = !bottom && n == 2 && shortLabels(actions);
        if (sideBySide) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < n; i++) {
                Button b = new Button(c, actions.get(i), bottom, d);
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -1, 1f);
                row.addView(b, bl);
            }
            panel.addView(row, new LinearLayout.LayoutParams(-1, (int) Theme.dp(c, 44f)));
        } else {
            for (int i = 0; i < n; i++) {
                Button b = new Button(c, actions.get(i), bottom, d);
                panel.addView(b, new LinearLayout.LayoutParams(-1, (int) Theme.dp(c, 44f)));
            }
        }

        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (bottom) {
            LinearLayout wrap = new LinearLayout(c);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding((int) Theme.dp(c, 8f), 0, (int) Theme.dp(c, 8f),
                    (int) Theme.dp(c, 10f));
            wrap.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            Panel cancel = new Panel(c, false);
            Button cb = new Button(c, new Action("取消", null, Theme.label(), true), false, d);
            cancel.addView(cb, new LinearLayout.LayoutParams(-1, (int) Theme.dp(c, 44f)));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
            cl.topMargin = (int) Theme.dp(c, 8f);
            wrap.addView(cancel, cl);
            d.setContentView(wrap);
        } else {
            d.setContentView(panel);
        }
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(null);
            w.setLayout(bottom ? -1 : (int) Theme.dp(c, 270f),
                    WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(bottom ? Gravity.BOTTOM : Gravity.CENTER);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.windowAnimations = 0;
            lp.dimAmount = 0.4f;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        d.show();
        return d;
    }

    private static boolean shortLabels(List<Action> a) {
        for (Action x : a) if (x.text.length() > 5) return false;
        return true;
    }

    static final class Panel extends LinearLayout {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hair = new Paint();
        private final RectF box = new RectF();
        private final float rad;
        private final boolean bottom;

        Panel(Context c, boolean bottom) {
            super(c);
            this.bottom = bottom;
            rad = Theme.dp(c, bottom ? Theme.RADIUS_CARD : 14f);
            bg.setColor(Theme.dark ? 0xFF2C2C2E : 0xFFF2F2F7 + 0x0D000000);
            bg.setColor(Theme.dark ? 0xEE2C2C2E : 0xF8FFFFFF);
            hair.setColor(Theme.separator());
            setClipToOutline(false);
        }

        @Override public void draw(Canvas canvas) {
            box.set(0, 0, getWidth(), getHeight());
            Path p = new Path();
            if (bottom) {
                p.addRoundRect(box, rad, rad, Path.Direction.CW);
            } else {
                p.addRoundRect(box, rad, rad, Path.Direction.CW);
            }
            int s = canvas.save();
            canvas.clipPath(p);
            canvas.drawPaint(bg);
            super.draw(canvas);
            canvas.restoreToCount(s);
        }
    }

    /** 按钮自己画发丝分隔线，避免依赖 LinearLayout 的 divider。 */
    static final class Button extends TextView {
        private final Paint hair = new Paint();
        private final Paint press = new Paint();
        private final Action action;
        private final boolean bottom;
        private boolean down;

        Button(Context c, Action a, boolean bottom, final Dialog owner) {
            super(c);
            action = a;
            this.bottom = bottom;
            setText(a.text);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_HEADLINE);
            getPaint().setFakeBoldText(a.bold);
            setTextColor(a.color);
            setGravity(Gravity.CENTER);
            setClickable(true);
            hair.setColor(Theme.separator());
            press.setColor(Theme.alpha(Theme.label(), 0.06f));
            setOnClickListener(v -> {
                Haptics.impact(getContext());
                owner.dismiss();
                if (a.run != null) a.run.run();
            });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) down = true;
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) down = false;
            invalidate();
            return super.onTouchEvent(e);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            if (down) canvas.drawRect(0, 0, w, h, press);
            canvas.drawRect(0, 0, w, Theme.dp(getContext(), 0.7f), hair);
            super.onDraw(canvas);
        }
    }
}

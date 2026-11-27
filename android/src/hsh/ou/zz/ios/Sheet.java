package hsh.ou.zz.ios;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** iOS 的 pageSheet：底部弹簧升起、顶部圆角、指示条可下拉关闭、背景变暗。 */
public class Sheet extends Dialog implements DragListener {
    private final RoundPanel panel;
    private final View scrim;
    private final GrabberView grab;
    private final float radius;
    private Runnable afterDismiss;
    private boolean busy;

    public Sheet(Context c, View content) {
        super(c, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        radius = Theme.dp(c, Theme.RADIUS_SHEET);

        FrameLayout root = new FrameLayout(c);
        scrim = new View(c);
        scrim.setBackgroundColor(0x66000000);
        scrim.setAlpha(0f);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss());
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        panel = new RoundPanel(c, radius);
        panel.setBackgroundColor(Theme.dark ? 0xFF1C1C1E : 0xFFF2F2F7);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        root.addView(panel, pl);

        grab = new GrabberView(c, this);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(-1, (int) Theme.dp(c, 30f));
        gl.topMargin = (int) Theme.dp(c, 4f);
        panel.addView(grab, gl);

        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, -2);
        cl.topMargin = (int) Theme.dp(c, 30f);
        panel.addView(content, cl);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(root);
        Window w = getWindow();
        if (w != null) {
            w.setLayout(-1, -1);
            w.setBackgroundDrawable(null);
            w.setWindowAnimations(0);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0f;
            w.setAttributes(lp);
        }
    }

    @Override public void begin() { busy = true; }

    @Override public void pull(float dy) {
        if (dy < 0f) dy *= 0.35f;
        panel.setTranslationY(dy);
        float h = Math.max(1f, panel.getHeight());
        scrim.setAlpha(Math.max(0f, 1f - dy / h));
    }

    @Override public void release(float dy, float velocity) {
        busy = false;
        if (dy > panel.getHeight() * 0.28f || velocity > 2600f) dismiss();
        else snapBack();
    }

    public Sheet title(String t) { grab.setLabel(t); return this; }

    public Sheet onDismissed(Runnable r) { afterDismiss = r; return this; }

    @Override public void show() {
        super.show();
        panel.post(() -> {
            panel.setTranslationY(panel.getHeight() + Theme.dp(getContext(), 40f));
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
            va.setDuration(Spring.durationMs(Spring.GENTLE_RESPONSE, Spring.GENTLE_DAMPING));
            va.setInterpolator(Spring.of(Spring.GENTLE_RESPONSE, Spring.GENTLE_DAMPING));
            float from = panel.getTranslationY();
            va.addUpdateListener(a -> {
                float p = (float) a.getAnimatedValue();
                panel.setTranslationY(from * (1f - p));
                scrim.setAlpha(p);
            });
            va.start();
        });
    }

    @Override public void dismiss() {
        float to = panel.getHeight() + Theme.dp(getContext(), 40f);
        float from = panel.getTranslationY();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(250);
        va.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        va.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            panel.setTranslationY(from + (to - from) * p);
            scrim.setAlpha(1f - p);
        });
        va.addListener(new DismissEnd(this));
        va.start();
    }

    private void finishDismiss() {
        if (afterDismiss != null) afterDismiss.run();
        try { super.dismiss(); } catch (IllegalArgumentException ignored) {}
    }

    static final class DismissEnd extends End {
        private final Sheet s;

        DismissEnd(Sheet s) { this.s = s; }

        @Override void ended() { s.finishDismiss(); }
    }

    private void snapBack() {
        float from = panel.getTranslationY();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(Spring.durationMs(0.4f, 0.95f));
        va.setInterpolator(Spring.of(0.4f, 0.95f));
        va.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            float y = from * (1f - p);
            panel.setTranslationY(y);
            scrim.setAlpha(Math.max(0f, 1f - y / Math.max(1f, panel.getHeight())));
        });
        va.start();
    }

    public View contentPanel() { return panel; }

    /** 抽象基类：把 AnimatorListenerAdapter 的匿名实现收敛成一个可复用的具名壳。 */
    abstract static class End extends AnimatorListenerAdapter {
        abstract void ended();

        @Override public void onAnimationEnd(Animator a) { ended(); }
    }

    /** 只有顶部两个圆角的容器，裁剪用 clipPath 而不是 outline，保证子 View 一起被切。 */
    static final class RoundPanel extends FrameLayout {
        private final float r;
        private final Path clip = new Path();

        RoundPanel(Context c, float r) {
            super(c);
            this.r = r;
            setClipToOutline(false);
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            clip.reset();
            clip.addRoundRect(new RectF(0, 0, w, h),
                    new float[]{r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(clip);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
        }

        @Override public void draw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            clip.reset();
            clip.addRoundRect(new RectF(0, 0, w, h),
                    new float[]{r, r, r, r, 0, 0, 0, 0}, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(clip);
            super.draw(canvas);
            canvas.restoreToCount(save);
        }
    }

    /** 顶部指示条：点击关闭，下拉关闭，松手回弹。 */
    static final class GrabberView extends View {
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final DragListener drag;
        private String label;
        private float downY, curDy;
        private boolean tracking;
        private float lastMoveTime, lastMoveY;
        private final int slop;

        GrabberView(Context c, DragListener drag) {
            super(c);
            this.drag = drag;
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
            bar.setColor(Theme.separator());
            text.setColor(Theme.label());
            text.setTextSize(Theme.sp(c, Theme.FONT_HEADLINE));
            text.setFakeBoldText(true);
            text.setTextAlign(Paint.Align.CENTER);
        }

        void setLabel(String s) { label = s; invalidate(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = e.getRawY();
                    curDy = 0f;
                    tracking = false;
                    lastMoveTime = e.getEventTime();
                    lastMoveY = e.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dy = e.getRawY() - downY;
                    if (!tracking && dy > slop) { tracking = true; drag.begin(); }
                    if (tracking) {
                        curDy = dy;
                        drag.pull(dy);
                    }
                    if (e.getEventTime() > lastMoveTime) {
                        lastMoveY = e.getRawY();
                        lastMoveTime = e.getEventTime();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (tracking) drag.release(curDy, 0f);
                    else dismissNow();
                    tracking = false;
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        private void dismissNow() {
            drag.begin();
            drag.pull(getHeight() * 0f);
            drag.release(getHeight() * 2f, 0f);
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float bw = Theme.dp(getContext(), 36f), bh = Theme.dp(getContext(), 5f);
            float top = Theme.dp(getContext(), 7f);
            canvas.drawRoundRect(new RectF((w - bw) / 2f, top, (w + bw) / 2f, top + bh),
                    bh / 2f, bh / 2f, bar);
            if (label != null) {
                canvas.drawText(label, w / 2f, getHeight() - Theme.dp(getContext(), 6f), text);
            }
        }
    }
}

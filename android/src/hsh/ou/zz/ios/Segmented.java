package hsh.ou.zz.ios;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;

import java.util.ArrayList;
import java.util.List;

/** UISegmentedControl：轨道半透明灰，选中段是带投影的胶囊，切换时胶囊做弹簧位移。 */
public class Segmented extends View {
    public interface OnPick { void onPick(int index); }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final List<String> titles = new ArrayList<>();
    private final float pad;
    private final float lift;
    private float pillPos;
    private float textSize;
    private int selected;
    private OnPick listener;
    private ValueAnimator runner;

    public Segmented(Context c) {
        super(c);
        pad = Theme.dp(c, 2f);
        lift = Theme.dp(c, 1.5f);
        track.setColor(Theme.dark ? 0x33787880 : 0x14767680);
        pill.setColor(Theme.dark ? 0xFF636366 : 0xFFFFFFFF);
        shadow.setColor(Theme.alpha(0xFF000000, Theme.dark ? 0.30f : 0.10f));
        label.setTextSize(Theme.sp(c, Theme.FONT_SUBHEAD));
        label.setTextAlign(Paint.Align.CENTER);
        textSize = label.getTextSize();
        setClickable(true);
        setFocusable(true);
    }

    public Segmented items(List<String> t) {
        titles.clear();
        titles.addAll(t);
        // 这个控件是自绘的（继承 View，文字画在 canvas 上），无障碍/自动化都看不到它。
        // 给一个 contentDescription，uiautomator 才能取到它的 bounds，脚本点击才可靠。
        setContentDescription(android.text.TextUtils.join(" ", t));
        if (selected >= t.size()) selected = 0;
        pillPos = selected;
        requestLayout();
        invalidate();
        return this;
    }

    public Segmented listener(OnPick l) { listener = l; return this; }

    public int selected() { return selected; }

    public void select(int i) { select(i, true); }

    public void select(int i, boolean animate) {
        if (i < 0 || i >= Math.max(1, titles.size())) return;
        selected = i;
        if (runner != null) runner.cancel();
        if (!animate) {
            pillPos = i;
            invalidate();
            return;
        }
        final float from = pillPos;
        runner = ValueAnimator.ofFloat(0f, 1f);
        runner.setDuration(Spring.durationMs(Spring.DEFAULT_RESPONSE, Spring.BOUNCY_DAMPING));
        runner.setInterpolator(Spring.of(Spring.DEFAULT_RESPONSE, Spring.BOUNCY_DAMPING));
        runner.addUpdateListener(a -> {
            pillPos = from + (i - from) * (float) a.getAnimatedValue();
            invalidate();
        });
        runner.start();
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), (int) Theme.dp(getContext(), 32f));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (titles.isEmpty()) return false;
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
        int n = titles.size();
        float seg = (getWidth() - 2 * pad) / n;
        int idx = (int) Math.floor((e.getX() - pad) / Math.max(1f, seg));
        idx = Math.max(0, Math.min(n - 1, idx));
        Haptics.selection(getContext());
        select(idx, true);
        if (listener != null) listener.onPick(idx);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
        return true;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        float rad = (h - 2 * pad) / 2f;
        r.set(pad, pad, w - pad, h - pad);
        canvas.drawRoundRect(r, rad, rad, track);
        if (!titles.isEmpty()) {
            int n = titles.size();
            float seg = (w - 2 * pad) / n;
            float cx = pad + seg * (pillPos + 0.5f);
            float pw = seg - pad * 2f;
            if (pw > 1f) {
                r.set(cx - pw / 2f, pad + lift, cx + pw / 2f, h - pad - lift);
                float pr = (h - 2 * pad - 2 * lift) / 2f;
                shadow.getAlpha();
                canvas.drawRoundRect(cx - pw / 2f, pad + lift * 2f, cx + pw / 2f, h - pad,
                        pr, pr, shadow);
                canvas.drawRoundRect(r, pr, pr, pill);
            }
            for (int i = 0; i < n; i++) {
                boolean on = i == selected;
                label.setColor(on ? Theme.label() : Theme.secondaryLabel());
                label.setFakeBoldText(on);
                canvas.drawText(titles.get(i), pad + seg * (i + 0.5f),
                        h / 2f + textSize * 0.36f, label);
            }
        }
        super.dispatchDraw(canvas);
    }
}

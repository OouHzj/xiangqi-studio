package hsh.ou.zz.connect;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.SystemClock;

import java.util.function.BooleanSupplier;
import android.view.accessibility.AccessibilityEvent;

/** 自动走子的执行端：把「起点/终点」两个屏幕坐标变成一次真实的按下-抬起。
 *  需要用户在系统设置里手动开启无障碍权限，本 App 不代开。 */
public class AutoMoveService extends AccessibilityService {
    public static volatile AutoMoveService active;
    private static volatile long lastTapAt;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        active = this;
        android.util.Log.d("XQdiag", "a11y connected");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }

    @Override public void onInterrupt() { }

    @Override public boolean onUnbind(android.content.Intent i) {
        if (active == this) active = null;
        return super.onUnbind(i);
    }

    public static boolean isOn() { return active != null; }

    /** 当前活动窗口的包名（第 725 轮：落子前用它确认目标在前台）。 */
    public static String activePackage() {
        AutoMoveService service = active;
        if (service == null) return null;
        try {
            android.view.accessibility.AccessibilityNodeInfo root = service.getRootInActiveWindow();
            if (root != null) {
                try {
                    CharSequence p = root.getPackageName();
                    if (p != null) return p.toString();
                } finally {
                    root.recycle();
                }
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** 点一下某个交叉点。返回手势是否被系统接受。 */
    public static boolean tap(float x, float y) {
        return swipe(x, y, x, y, 90);
    }

    /** 从起点拖到终点；很多象棋 App 支持拖拽走子。 */
    public static boolean swipe(float x0, float y0, float x1, float y1, long ms) {
        AutoMoveService s = active;
        android.util.Log.d("XQdiag", "swipe " + x0 + "," + y0 + " -> " + x1 + "," + y1
                + " active=" + (s != null));
        if (s == null) return false;
        long now = SystemClock.uptimeMillis();
        if (now - lastTapAt < 120) return false;
        lastTapAt = now;
        Path p = new Path();
        p.moveTo(x0, y0);
        p.lineTo(x1, y1);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(p, 0, Math.max(60, ms));
        GestureDescription g = new GestureDescription.Builder().addStroke(stroke).build();
        try {
            return s.dispatchGesture(g, null, null);
        } catch (Exception e) {
            return false;
        }
    }

    /** 两步点击：先点起点再点终点，兼容只能点选的操作方式。 */
    public static boolean tapMove(float x0, float y0, float x1, float y1, BooleanSupplier allowed) {
        AutoMoveService service = active;
        if (service == null || !allowed.getAsBoolean() || !tap(x0, y0)) return false;
        new android.os.Handler(service.getMainLooper()).postDelayed(() -> {
            if (active == service && allowed.getAsBoolean()) tap(x1, y1);
        }, 350);
        return true;
    }
}

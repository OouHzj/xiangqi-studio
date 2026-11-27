package hsh.ou.zz.ios;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** iOS 的三种触感：selection（拨盘/分段）、impact（按钮/落子）、notify（结果）。
 *  模拟器上 Vibrator 可能不存在，全部静默降级。 */
public final class Haptics {
    private static Vibrator of(Context c) {
        Object v = c.getSystemService(Context.VIBRATOR_SERVICE);
        return v instanceof Vibrator ? (Vibrator) v : null;
    }

    public static void selection(Context c) { fire(c, 8); }

    public static void impact(Context c) { fire(c, 14); }

    public static void heavy(Context c) { fire(c, 28); }

    public static void notify(Context c) {
        Vibrator v = of(c);
        if (v == null || !v.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createWaveform(new long[]{0, 18, 60, 18}, -1));
            } else {
                v.vibrate(18);
            }
        } catch (Exception ignored) {}
    }

    private static void fire(Context c, int ms) {
        Vibrator v = of(c);
        if (v == null || !v.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(ms);
            }
        } catch (Exception ignored) {}
    }

    private Haptics() {}
}

package hsh.ou.zz.ios;

import android.view.animation.Interpolator;

import java.util.HashMap;
import java.util.Map;

/** SwiftUI 风格的阻尼弹簧。response 是「一次完整振荡的周期」秒数，damping 是阻尼比（1 = 临界）。
 *  曲线用数值积分预先采样成表，避免每帧解方程；settling 时间取振幅与速度同时收敛的那一刻。 */
public final class Spring {
    public static final float DEFAULT_RESPONSE = 0.35f;
    public static final float DEFAULT_DAMPING = 0.86f;
    public static final float BOUNCY_RESPONSE = 0.45f;
    public static final float BOUNCY_DAMPING = 0.62f;
    public static final float GENTLE_RESPONSE = 0.5f;
    public static final float GENTLE_DAMPING = 1.0f;

    private static final Map<Long, Interpolator> CACHE = new HashMap<>();

    public static Interpolator of(float responseSeconds, float damping) {
        long key = (long) (responseSeconds * 1000) * 100000L + (long) (damping * 1000);
        Interpolator hit = CACHE.get(key);
        if (hit != null) return hit;
        Interpolator made = build(responseSeconds, damping);
        CACHE.put(key, made);
        return made;
    }

    public static Interpolator standard() { return of(DEFAULT_RESPONSE, DEFAULT_DAMPING); }
    public static Interpolator bouncy() { return of(BOUNCY_RESPONSE, BOUNCY_DAMPING); }
    public static Interpolator gentle() { return of(GENTLE_RESPONSE, GENTLE_DAMPING); }

    /** 与 Spring.of 同一条曲线的显式时长版本，供 ValueAnimator 使用。 */
    public static long durationMs(float responseSeconds, float damping) {
        long key = (long) (responseSeconds * 1000) * 100000L + (long) (damping * 1000);
        of(responseSeconds, damping);
        Long d = DURATIONS.get(key);
        return d == null ? (long) (responseSeconds * 1000) : d;
    }

    private static final Map<Long, Long> DURATIONS = new HashMap<>();

    private static Interpolator build(float responseSeconds, float damping) {
        final int steps = 120;
        float zeta = Math.max(0.05f, damping);
        float w0 = (float) (2 * Math.PI / Math.max(0.02f, responseSeconds));
        float dt = 1f / 240f;
        float x = 0f, v = 0f;
        float[] samples = new float[4096];
        int n = 0;
        samples[n++] = 0f;
        float t = 0f;
        float settle = 0f;
        for (int i = 0; i < 4000; i++) {
            float a = -w0 * w0 * (x - 1f) - 2f * zeta * w0 * v;
            v += a * dt;
            x += v * dt;
            t += dt;
            if (n < samples.length) samples[n++] = x;
            boolean done = Math.abs(1f - x) < 0.0015f && Math.abs(v) < 0.0025f;
            if (done) { settle = t; break; }
        }
        if (settle <= 0f) settle = t;
        int keep = Math.max(2, Math.min(n, (int) (settle / dt) + 1));
        final float[] out = new float[steps + 1];
        for (int i = 0; i <= steps; i++) {
            float pos = (i / (float) steps) * (keep - 1);
            int lo = (int) pos;
            int hi = Math.min(keep - 1, lo + 1);
            float frac = pos - lo;
            out[i] = samples[lo] * (1 - frac) + samples[hi] * frac;
        }
        out[0] = 0f;
        out[steps] = 1f;
        DURATIONS.put((long) (responseSeconds * 1000) * 100000L + (long) (damping * 1000),
                (long) (settle * 1000f));
        return new Table(out);
    }

    /** 采样表插值器，同时把表暴露给需要手动推进动画的代码（GameView 每帧自绘）。 */
    public static final class Table implements Interpolator {
        public final float[] samples;

        Table(float[] samples) { this.samples = samples; }

        @Override public float getInterpolation(float input) {
            float p = input < 0f ? 0f : (input > 1f ? 1f : input);
            float pos = p * (samples.length - 1);
            int lo = (int) pos;
            int hi = Math.min(samples.length - 1, lo + 1);
            float f = pos - lo;
            return samples[lo] * (1 - f) + samples[hi] * f;
        }
    }

    private Spring() {}
}

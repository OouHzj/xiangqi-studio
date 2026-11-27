package hsh.ou.zz;

/**
 * 评估拆解：把静态评估分成"物质"和"位置/仕相"两块（纯逻辑，宿主机可测）。
 *
 * <p>统一成**红方视角**，所以不论轮到谁走，"合计"的正负含义都一样；
 * 引擎内部的 `evaluate()` 是走子方视角，这里做了一次换算。
 */
public final class EvalBreakdown {

    /** 红方视角的纯子力差（cp）。 */
    public final int material;
    /** 红方视角的位置表 + 仕相加成（cp）。 */
    public final int positional;
    /** 红方视角合计。 */
    public final int total;

    private EvalBreakdown(int material, int positional, int total) {
        this.material = material;
        this.positional = positional;
        this.total = total;
    }

    /** 按盘面算一份拆解（不建置换表，UI 里随手就能调）。 */
    public static EvalBreakdown of(Board b) {
        return of(b.sq, b.redToMove);
    }

    public static EvalBreakdown of(int[] sq, boolean redToMove) {
        int material = XqSearch.materialOf(sq);
        int moverView = XqSearch.evaluateOf(sq, redToMove);
        int side = redToMove ? 1 : -1;
        int totalRed = moverView * side;
        return new EvalBreakdown(material, totalRed - material, totalRed);
    }

    /** 一行文字：`物质 +0.00 · 位置 +0.35 · 合计 +0.35`。 */
    public String line() {
        return "物质 " + cp(material) + " · 位置 " + cp(positional) + " · 合计 " + cp(total);
    }

    /** 两手之间的变化：`物质 -0.90 · 位置 -1.72`（盘面视角已统一，直接相减）。 */
    public static String delta(EvalBreakdown before, EvalBreakdown after) {
        if (before == null || after == null) return "";
        return "物质 " + cp(after.material - before.material)
                + " · 位置 " + cp(after.positional - before.positional);
    }

    static String cp(int v) {
        return (v >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", v / 100f);
    }
}

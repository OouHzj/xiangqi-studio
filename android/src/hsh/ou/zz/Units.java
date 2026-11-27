package hsh.ou.zz;

/** 第 838 轮：全应用唯一的"cp → 分"换算。
 *
 *  <p>皮卡鱼口径是 500cp = 1 分，内置 Java 引擎是 100cp = 1 分。
 *  以前复盘报告里写死 `/100f`（当兵算），候选行却按 `cpPerPoint()`（500 或 100）算，
 *  于是同一局出现"当前评估 +27.47、候选行 +5.49"这种自相矛盾的数字。
 */
public final class Units {
    /** 多少 cp 记作 1 分。由 Engine.cpPerPoint() 同步；未同步时按内置引擎的 100。 */
    public static volatile float perPoint = 100f;   // 默认按内置引擎（100cp=1 分）；皮卡鱼由 Engine 同步成 500

    private Units() {
    }

    public static void use(float cpPerPoint) {
        if (cpPerPoint > 0f) perPoint = cpPerPoint;
    }

    /** 带符号的"分"文本，两位小数。 */
    public static String text(int cp) {
        float v = cp / perPoint;
        return (v >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", v);
    }

    /** 不带正号（负数仍带负号）。 */
    public static String mag(int cp) {
        return String.format(java.util.Locale.US, "%.2f", cp / perPoint);
    }
}

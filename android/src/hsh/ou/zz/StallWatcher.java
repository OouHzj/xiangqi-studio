package hsh.ou.zz;

/**
 * 「引擎是不是哑了」的判定（纯逻辑，宿主机可测）。
 *
 * <p>界面上一句「等待引擎输出」可以一直挂着，用户分不清是"在算"还是"死了"。
 * 这里只回答一个问题：距上次输出已经过去很久了吗？
 */
public final class StallWatcher {

    /** 多久没有任何 info 就认为不正常（毫秒）。5 秒一手的默认单步时长下，15 秒足够宽松。 */
    public static final int SILENT_MS = 15000;

    private StallWatcher() {
    }

    /**
     * @param now        当前时间
     * @param lastInfoAt 最近一次收到 info 的时间（0 表示还没开始，不判）
     * @param warned     已经提示过就别再提示
     */
    public static boolean shouldWarn(long now, long lastInfoAt, boolean warned) {
        if (warned) return false;
        if (lastInfoAt <= 0) return false;
        return now - lastInfoAt >= SILENT_MS;
    }

    /** 提示文案（放在状态栏，不打断用户操作）。 */
    public static String warnText() {
        return "引擎 15 秒无输出，点「即时分析」重试";
    }
}

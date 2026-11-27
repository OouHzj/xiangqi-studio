package hsh.ou.zz;

/**
 * 复盘报告的抬头（纯逻辑，宿主机可测）。
 *
 * <p>复制出去的文本要能独立成档：不写清"哪一局、什么时候、谁在算"，过两天自己都看不懂。
 */
public final class ReportHeader {

    private ReportHeader() {
    }

    /**
     * @param when      生成时间（字符串，由调用方格式化好，便于测试）
     * @param plies     总手数
     * @param redToMove 当前轮到谁走
     * @param engineTag 引擎标识（"内置引擎" / "皮卡鱼"），可空
     * @param rootFen   根局面 FEN，可空
     */
    public static String describe(String when, int plies, boolean redToMove,
                                  String engineTag, String rootFen) {
        return describe(when, plies, redToMove, engineTag, rootFen, -1, 0);
    }

    /**
     * 第 841 轮：报告抬头同时给"当前局面"和"起局"。
     *
     * <p>以前只写根局面，于是"共 8 手"的报告里 FEN 还是开局摆放，复制出去没法复盘。
     *
     * @param curFen  当前局面的 FEN（可空）
     * @param rootFen 起局 FEN（可空；与当前相同则不重复写）
     */
    public static String describe(String when, int plies, boolean redToMove, String engineTag,
                                  String curFen, String rootFen, int depth, long knps) {
        String line = describe(when, plies, redToMove, engineTag, null, depth, knps);
        String cur = curFen == null ? "" : curFen.trim();
        String root = rootFen == null ? "" : rootFen.trim();
        StringBuilder sb = new StringBuilder(line);
        if (!cur.isEmpty()) sb.append("\n局面 ").append(cur);
        if (!root.isEmpty() && !root.equals(cur)) sb.append("\n起局 ").append(root);
        return sb.toString();
    }

    /**
     * @param depth 引擎当前搜到的层数（≤0 表示没有分析数据，不写）
     * @param knps  每秒千节点数（≤0 不写）
     */
    public static String describe(String when, int plies, boolean redToMove,
                                  String engineTag, String rootFen, int depth, long knps) {
        StringBuilder sb = new StringBuilder();
        sb.append(when == null || when.trim().isEmpty() ? "（未知时间）" : when.trim());
        sb.append(" · 共 ").append(Math.max(0, plies)).append(" 手");
        sb.append(" · 轮到").append(redToMove ? "红方" : "黑方");
        if (engineTag != null && !engineTag.trim().isEmpty()) {
            sb.append(" · ").append(engineTag.trim());
        }
        if (depth > 0) sb.append(" · 深度 ").append(depth);
        if (knps > 0) sb.append(" · ").append(knps).append(" knps");
        if (rootFen != null && !rootFen.trim().isEmpty()) {
            sb.append("\n局面 ").append(rootFen.trim());
        }
        return sb.toString();
    }
}

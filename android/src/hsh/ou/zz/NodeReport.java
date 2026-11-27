package hsh.ou.zz;

/**
 * 单手小结：这一手在"库 / 引擎 / 静态评估"三个维度上的样子（纯逻辑，宿主机可测）。
 *
 * <p>复盘报告一次给全盘；这个给"就看这一手"。数据全部来自节点上已经记好的字段，
 * 不重新搜索，所以点开是瞬时的。
 */
public final class NodeReport {

    private NodeReport() {
    }

    /**
     * @param ply      第几手（1 开始）
     * @param node     着法节点
     * @param before   走这一手之前的静态拆解（可空）
     * @param after    走完之后的静态拆解（可空）
     */
    public static String build(int ply, GameTree.Node node, EvalBreakdown before, EvalBreakdown after) {
        return build(ply, node, null, null, before, after);
    }

    /**
     * @param parentBest 父局面里引擎的首选着法（UCI，可空）；用来回答"这一手是不是引擎那手"
     * @param parentBestSan 同上的人类可读写法（可空，空则退回 UCI）
     */
    public static String build(int ply, GameTree.Node node, String parentBest, String parentBestSan,
                               EvalBreakdown before, EvalBreakdown after) {
        if (node == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("第 ").append(ply).append(" 手 ").append(node.san == null ? "" : node.san);
        if ((node.flag & GameTree.FLAG_BOOK) != 0) sb.append("（来自开局库）");

        if ((node.flag & GameTree.FLAG_BOOK) != 0) {
            sb.append("\n库内分 ").append(cp(node.score));
        }
        if (node.engineDepth >= 0) {
            sb.append("\n引擎分 ").append(cp(node.engineCp)).append("（深 ").append(node.engineDepth).append("）");
            StringBuilder diag = new StringBuilder();
            if (node.engineTt >= 0) diag.append(" · 置换 ").append(node.engineTt).append('%');
            if (node.engineNodes > 0) {
                diag.append(" · 节点 ").append(node.engineNodes >= 10000
                        ? (node.engineNodes / 1000) + "k" : String.valueOf(node.engineNodes));
            }
            if (diag.length() > 0) sb.append("\n分析：").append(diag.substring(3));
            if ((node.flag & GameTree.FLAG_BOOK) != 0) {
                int d = node.score - node.engineCp;
                sb.append("\n两者相差 ").append(Math.abs(d)).append("cp")
                        .append(BookCompare.notable(d) ? "（分歧明显）" : "");
            }
        } else {
            sb.append("\n引擎分 —（还没分析到这个局面）");
        }

        if (parentBest != null && !parentBest.isEmpty()) {
            String shown = parentBestSan == null || parentBestSan.isEmpty() ? parentBest : parentBestSan;
            boolean wasBest = parentBest.equals(Notation.packedToUci(node.packed));
            sb.append("\n\n引擎首选：").append(shown)
                    .append(wasBest ? "（这一手正是首选）" : "（这一手不是首选）");
        }

        if (before != null && after != null) {
            sb.append("\n\n静态：").append(before.line())
                    .append("\n  → ").append(after.line())
                    .append("\n  变化 ").append(EvalBreakdown.delta(before, after));
        }
        return sb.toString();
    }

    static String cp(int v) {
        return (v >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", v / 100f);
    }
}

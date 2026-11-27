package hsh.ou.zz;

/**
 * 复盘报告导出成 `.md` 的命名规则（纯逻辑，宿主机可测）。
 *
 * <p>报告是纯文本，用 `.md` 落盘的好处是：手机文件管理器、电脑、markdown 编辑器都能直接看。
 */
public final class ReportExport {

    /** 报告里已知的节名（用前缀匹配，容忍后面带数字/说明）。 */
    private static final String[] SECTIONS = {
            "总步数", "开局", "引擎首选吻合", "库内推荐", "红方最大失误", "黑方最大失误",
            "走势", "战术落差最大", "当前评估"
    };

    /** `FEN xxx` 那一行包成行内代码，方便在阅读器里整段复制。 */
    static String wrapFen(String block) {
        String[] lines = block.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            // 报告里这一行写作「局面 …」（更早的格式是「FEN …」），两种都包
            if (!l.contains("`")) {
                if (l.startsWith("局面 ")) lines[i] = "局面 `" + l.substring(3).trim() + "`";
                else if (l.startsWith("FEN ")) lines[i] = "FEN `" + l.substring(4).trim() + "`";
            }
        }
        return String.join("\n", lines);
    }

    private static boolean isKnownSection(String head) {
        for (String s : SECTIONS) {
            if (head.startsWith(s)) return true;
        }
        return false;
    }

    private ReportExport() {
    }

    /** `复盘-1104-1530.md`（月日-时分）。 */
    public static String mdName(long epochMs) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(epochMs);
        return String.format(java.util.Locale.US, "复盘-%02d%02d-%02d%02d.md",
                c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH),
                c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE));
    }

    /**
     * 报告正文加一级标题，并把各节小标题渲染成 `## `（markdown 阅读器里能折叠导航）。
     *
     * <p>判定规则很保守：按空行切块，某块**第一行以「：」结尾、且没有前导空格**就当小节标题。
     * 这样"总步数 8 手 · 库命中 2 手"这种正文不会被误当成标题。
     */
    public static String markdown(String body) {
        String b = body == null ? "" : body.trim();
        StringBuilder out = new StringBuilder("# 象棋分析 · 复盘报告\n\n");
        String[] chunks = b.split("\n\n");
        for (String chunk : chunks) {
            String c = chunk.trim();
            if (c.isEmpty()) continue;
            int nl = c.indexOf('\n');
            String first = nl < 0 ? c : c.substring(0, nl);
            int colon = first.indexOf('：');
            // 标题判定：冒号前不超过 12 个字、没有空白，说明这是个节名（`开局：…`、`走势：…`）
            String head = colon > 0 ? first.substring(0, colon) : "";
            boolean isHeading = colon > 0 && isKnownSection(head);
            if (isHeading) {
                out.append("## ").append(head).append('\n');
                String rest = first.substring(colon + 1).trim();
                if (!rest.isEmpty()) out.append(rest).append('\n');
                if (nl >= 0) out.append(c.substring(nl + 1)).append('\n');
                out.append('\n');
            } else {
                out.append(wrapFen(c)).append("\n\n");
            }
        }
        return out.toString().trim() + "\n";
    }
}

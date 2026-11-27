package hsh.ou.zz;

/**
 * 棋谱文本的归一化（纯逻辑，宿主机可测）。
 *
 * <p>历史包袱：早期 `.hsh` 文件是
 * <pre>
 * FEN|rnbakabnr/9/...
 * TURN|w
 * 1|0|h2e2|炮二平五|注释
 * </pre>
 * 而 `GameTree.export()` 现在自带 {@code #fen|} 头。两种都要能读——旧文件不能因为换了格式就打不开。
 */
public final class GameText {

    private GameText() {
    }

    /** 看起来像不像一份棋谱（至少有一行 `id|parent|uci` 结构）。 */
    public static boolean looksLikeRecord(String text) {
        if (text == null) return false;
        for (String line : text.split("\n")) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("#") || s.startsWith("FEN|") || s.startsWith("TURN|")) continue;
            String[] f = s.split("\\|");
            if (f.length >= 3) return true;
        }
        return false;
    }

    /**
     * 把任何历史格式转成 {@code GameTree.importText} 认识的文本。
     *
     * <p>规则：已经有 {@code #fen|} 头就原样返回；老格式则把 FEN|/TURN| 合成一行 {@code #fen|}
     * 放到最前面，其余行保持原样。
     */
    public static String normalize(String text) {
        if (text == null) return "";
        String body = text.replace("\r\n", "\n").replace('\r', '\n');
        if (body.contains("#fen|")) return body;

        String fen = null;
        String turn = "w";
        StringBuilder rest = new StringBuilder();
        for (String line : body.split("\n")) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            if (s.startsWith("FEN|")) {
                fen = s.substring(4).trim();
                continue;
            }
            if (s.startsWith("TURN|")) {
                turn = "b".equals(s.substring(5).trim()) ? "b" : "w";
                continue;
            }
            rest.append(s).append('\n');
        }
        if (fen == null) {
            // 没有 FEN 头：当作标准开局（老导出就是这样）
            return rest.toString();
        }
        String full = fen.indexOf(' ') >= 0 ? fen : fen + " " + turn + " - - 0 1";
        return "#fen|" + full + "\n" + rest;
    }
}

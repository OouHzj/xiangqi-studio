package hsh.ou.zz;

/**
 * 从"分享进来的文本"里认出局面（纯逻辑，宿主机可测）。
 *
 * <p>别人用微信发来一段棋谱、或者从别的分析软件复制了一段 FEN，选中→分享→本 App，
 * 这里负责从一堆闲聊文字里把**能用的部分**挑出来。认不出就老老实实返回 null。
 */
public final class SharedInbox {

    private SharedInbox() {
    }

    /** 文本里有没有完整棋谱（`#fen|` 开头的那份导出格式）。 */
    public static String extractRecord(String text) {
        if (text == null) return null;
        int at = text.indexOf("#fen|");
        if (at < 0) return null;
        String rec = text.substring(at).trim();
        return rec.isEmpty() ? null : rec;
    }

    /**
     * 找到聊天文字中的棋盘和行棋方。如果有完整的六段 FEN，也保留计数信息。
     */
    public static String extractFen(String text) {
        if (text == null || text.isEmpty()) return null;
        for (String line : text.split("\\r?\\n")) {
            String[] tokens = line.split("[\\s，。；、：:（）()【】]+");
            for (int i = 0; i < tokens.length; i++) {
                String board = tokens[i];
                if (!looksLikeFen(board)) continue;
                if (i + 1 == tokens.length) return board;
                String side = tokens[i + 1];
                if (!side.equals("w") && !side.equals("b")) return board;
                if (i + 5 < tokens.length && tokens[i + 2].equals("-") && tokens[i + 3].equals("-")
                        && tokens[i + 4].matches("[0-9]+") && tokens[i + 5].matches("[0-9]+")) {
                    return board + " " + side + " - - " + tokens[i + 4] + " " + tokens[i + 5];
                }
                return board + " " + side;
            }
        }
        return null;
    }

    /**
     * 找棋谱文件名（`回放-1104-015238.hsh` 这种）。
     *
     * <p>只接受**纯文件名**：带 `/`、`\` 或 `..` 一律拒绝——分享进来的文本不可信，
     * 不能让一个名字把读文件的范围带出棋谱目录。
     */
    public static String extractFileName(String text) {
        if (text == null) return null;
        for (String token : text.split("[\\s，。；、：:（）()【】\"']+")) {
            String t = token.trim();
            if (!t.toLowerCase(java.util.Locale.US).endsWith(".hsh")) continue;
            if (t.contains("/") || t.contains("\\") || t.contains("..")) return null;
            if (t.length() > 64) return null;
            return t;
        }
        return null;
    }

    /**
     * 认不出内容时给的操作建议（不是"失败"就完事）。
     */
    public static String failureText() {
        return "没认出棋谱或 FEN · 把 FEN 单独放一行再分享试试";
    }

    /** 宽松判断：`rnbakabnr/9/1c5c1/...` 这种。 */
    public static boolean looksLikeFen(String s) {
        if (s == null) return false;
        int slash = 0;
        int rankChars = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '/') {
                slash++;
                rankChars = 0;
            } else if ("rnbakcpRNBAKCP123456789".indexOf(c) >= 0) {
                if (++rankChars > 9) return false;
            } else if (c == 'w' || c == 'b' || c == ' ' || c == '-') {
                break;
            } else {
                return false;
            }
        }
        return slash == 9;
    }
}

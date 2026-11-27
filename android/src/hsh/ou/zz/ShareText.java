package hsh.ou.zz;

import java.util.List;

/**
 * 分享用的纯文本（纯逻辑，宿主机可测）。
 *
 * <p>不联网也能分享：拼成一段 `FEN + 着法 + 引擎分`，交给系统分享面板（微信/短信/备忘录都行）。
 * 格式刻意做成"人能读、程序也能用"——FEN 单独一行，方便对方粘进任何象棋软件。
 */
public final class ShareText {

    /** 附在分享文本末尾的一句说明：告诉对方这段文字本 App 能直接吃下。 */
    public static final String FOOTER = "— 用「象棋分析」可直接打开这段文字（FEN 或 .hsh 文件名）";

    private ShareText() {
    }

    /**
     * @param plies      已经走了几手
     * @param redToMove  现在轮到谁
     * @param fen        当前局面
     * @param sans       着法列表（中文记谱，按顺序）
     * @param evalText   引擎评估（可为空）
     */
    public static String build(int plies, boolean redToMove, String fen, List<String> sans, String evalText) {
        StringBuilder sb = new StringBuilder("【象棋分析】第 ").append(Math.max(0, plies)).append(" 步 · ")
                .append(redToMove ? "红方走" : "黑方走");
        if (fen != null && !fen.isEmpty()) sb.append('\n').append("FEN ").append(fen.trim());
        String moves = movesLine(sans);
        if (!moves.isEmpty()) sb.append('\n').append("着法 ").append(moves);
        if (evalText != null && !evalText.isEmpty()) sb.append('\n').append("引擎 ").append(evalText);
        sb.append('\n').append(FOOTER);
        return sb.toString();
    }

    /** `1. 炮二平五 马8进7 2. 兵七进一`：每两着一个回合号。 */
    public static String movesLine(List<String> sans) {
        if (sans == null || sans.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sans.size(); i++) {
            String san = sans.get(i) == null ? "" : sans.get(i);
            if (i % 2 == 0) {
                if (i > 0) sb.append(' ');
                sb.append(i / 2 + 1).append(". ");
            } else {
                sb.append(' ');
            }
            sb.append(san);
        }
        return sb.toString().trim();
    }
}

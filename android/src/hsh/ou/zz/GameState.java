package hsh.ou.zz;

/**
 * 终局判定（纯 Java，不依赖 Android，宿主机可直接单测）。
 *
 * <p>象棋规则：被将死与被困毙（无子可动）都算输；同一局面三次重复判和。
 */
public final class GameState {

    private GameState() {}

    /** 走子方是否还有合法着法。 */
    public static boolean hasLegalMove(Board b) {
        return b.hasLegalMove();
    }

    /**
     * 终局结论；未终局返回 null。
     *
     * @param repetition 当前局面在主变里出现的次数
     */
    public static String over(Board b, int repetition) {
        boolean sideRed = b.redToMove;
        if (!hasLegalMove(b)) {
            int king = b.kingSq(sideRed);
            boolean inCheck = king >= 0 && b.attacked(king, !sideRed);
            String who = sideRed ? "红方" : "黑方";
            String winner = sideRed ? "黑方胜" : "红方胜";
            return who + (inCheck ? "被将死" : "被困毙") + "（" + winner + "）";
        }
        if (repetition >= 3) return "三次重复，和棋";
        return null;
    }

    /**
     * 三次重复时的细分结论：**长将判负**（中国象棋规则：一方连续将军形成循环，将军方输）。
     *
     * <p>{@link #over(Board, int)} 只知道"重复了几次"，只能给出保守的"和棋"；
     * 这里再结合每一步"是不是将军"，才能把长将和普通重复区分开。
     *
     * @param red   每一手是否红方走的（下标 0 = 循环段第一手）
     * @param check 每一手走完是否将军（同上）
     * @param from  循环段的起始下标，之前的棋不参与判定
     */
    public static String verdict(boolean[] red, boolean[] check, int from) {
        return verdict(red, check, from, RULE_CN);
    }

    /** 棋规：0 亚洲 / 1 中国 / 2 天天（与 Settings.RULES 同序）。 */
    public static final int RULE_ASIA = 0;
    public static final int RULE_CN = 1;
    public static final int RULE_TT = 2;

    /**
     * 按棋规给重复局面的结论（第 691 轮落地）。
     *
     * <p>三套规则的差异只在"长将"上：中国棋规长将判负，亚洲棋规长将作和，
     * 天天棋规按平台惯例同样作和。"三次重复"本身三套都是和棋。
     */
    public static String verdict(boolean[] red, boolean[] check, int from, int rule) {
        if (red == null || check == null || red.length != check.length) {
            return "三次重复，和棋";
        }
        int start = Math.max(0, Math.min(from, red.length));
        boolean redMoved = false, blackMoved = false;
        boolean redAllCheck = true, blackAllCheck = true;
        for (int i = start; i < red.length; i++) {
            if (red[i]) {
                redMoved = true;
                if (!check[i]) redAllCheck = false;
            } else {
                blackMoved = true;
                if (!check[i]) blackAllCheck = false;
            }
        }
        if (redMoved && blackMoved && redAllCheck && blackAllCheck) return "双方长将，和棋";
        boolean perpetualRed = redMoved && redAllCheck;
        boolean perpetualBlack = blackMoved && blackAllCheck;
        if (rule == RULE_ASIA || rule == RULE_TT) {
            // 亚洲/天天：长将作和，不做判负
            if (perpetualRed) return "红方长将，按" + ruleName(rule) + "作和";
            if (perpetualBlack) return "黑方长将，按" + ruleName(rule) + "作和";
            return "三次重复，和棋";
        }
        if (perpetualRed) return "红方长将，判负（黑方胜）";
        if (perpetualBlack) return "黑方长将，判负（红方胜）";
        return "三次重复，和棋";
    }

    static String ruleName(int rule) {
        if (rule == RULE_ASIA) return "亚洲棋规";
        if (rule == RULE_TT) return "天天棋规";
        return "中国棋规";
    }

    /** 无吃子和棋的门槛：60 回合（双方各 60 着）= 120 个半步。 */
    public static final int NO_CAPTURE_PLIES = 120;

    /** 状态栏提示从多少回合开始显示（太早显示是噪音）。 */
    public static final int PROGRESS_NOTE_FROM_MOVES = 5;

    /**
     * 无吃子和棋：中国象棋「六十回合内双方都未吃子」判和。
     *
     * @param plies 距上一次吃子已经走了多少个半步
     */
    public static String noCaptureVerdict(int plies) {
        return plies >= NO_CAPTURE_PLIES ? "60 回合无吃子，和棋" : null;
    }

    /**
     * 状态栏里的"无进展"提示，例如 {@code " · 42 回合无吃子"}；不到门槛返回空串。
     *
     * @param plies 距上一次吃子已经走了多少个半步
     */
    public static String progressNote(int plies) {
        int moves = plies / 2;
        if (moves < PROGRESS_NOTE_FROM_MOVES) return "";
        return " · " + moves + " 回合无吃子";
    }
}

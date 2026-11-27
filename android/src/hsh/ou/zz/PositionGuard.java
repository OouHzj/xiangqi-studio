package hsh.ou.zz;

/**
 * 局面"值不值得分析"的门槛（纯逻辑，宿主机可测）。
 *
 * <p>只剩两个帅（或再加一两个子）的局面，引擎一步就能搜到最大深度、分值极端，
 * 对用户没有任何参考价值，还会让"深度 64"这种数字吓人。这里给一个最低子数门槛。
 */
public final class PositionGuard {

    /** 少于这个子数就不自动分析（将帅本身算 2 个）。 */
    public static final int MIN_PIECES = 4;

    private PositionGuard() {
    }

    public static int pieces(int[] sq) {
        if (sq == null) return 0;
        int n = 0;
        for (int p : sq) {
            if (p != 0) n++;
        }
        return n;
    }

    public static boolean tooSimple(int[] sq) {
        return pieces(sq) < MIN_PIECES;
    }

    public static String hint() {
        return "局面过于简陋（少于 4 子），不做分析";
    }
}

import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.TapFlow;

/**
 * 「点两下走一步」闸门。
 *
 * <p>覆盖五种点击语义：选中 / 落子 / 换选中 / 点自己取消 / 点空格取消。
 * 这段逻辑以前散在 Activity 与 GameView 里，最怕"两处理解不一致"。
 */
public class TapFlowTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        Board b = new Board();
        int h2 = Notation.uciToPacked("h2e2") / 90;    // 红炮起点（h2）
        int e2 = Notation.uciToPacked("h2e2") % 90;    // 目标（e2）
        int a0 = 0;                                    // 左上角（黑車）

        // 1) 没选中 + 点自己的子 → SELECT
        TapFlow.Step s1 = TapFlow.decide(-1, h2, b);
        checkEq("select-own-piece", TapFlow.Action.SELECT, s1.action);
        checkEq("select-target", h2, s1.from);

        // 2) 已选中 + 点合法目标 → MOVE
        TapFlow.Step s2 = TapFlow.decide(h2, e2, b);
        checkEq("move-to-legal", TapFlow.Action.MOVE, s2.action);
        checkEq("move-from", h2, s2.from);
        checkEq("move-to", e2, s2.to);

        // 3) 已选中 + 点另一个自己的子 → 换选中
        int a9 = 9 * 9;                                // 红俥（红方底线第一格）
        TapFlow.Step s3 = TapFlow.decide(h2, a9, b);
        checkEq("reselect-own", TapFlow.Action.SELECT, s3.action);
        checkEq("reselect-target", a9, s3.from);

        // 4) 再点自己 → 取消
        TapFlow.Step s4 = TapFlow.decide(h2, h2, b);
        checkEq("tap-self-clears", TapFlow.Action.CLEAR, s4.action);

        // 5) 点空格且不是合法目标 → 取消（而不是把空格外选中）
        int empty = 4 * 9 + 4;                         // 棋盘中央空点
        TapFlow.Step s5 = TapFlow.decide(h2, empty, b);
        checkEq("tap-empty-clears", TapFlow.Action.CLEAR, s5.action);

        // 6) 点对方子但不是合法目标 → 换选中到那一格（红方不能吃自己人，黑子可以看）
        TapFlow.Step s6 = TapFlow.decide(h2, a0, b);
        checkEq("tap-enemy-selects", TapFlow.Action.SELECT, s6.action);
        checkEq("tap-enemy-target", a0, s6.from);

        // 7) 越界/空棋盘安全
        checkEq("bad-index-clears", TapFlow.Action.CLEAR, TapFlow.decide(3, -5, b).action);
        checkEq("null-board-clears", TapFlow.Action.CLEAR, TapFlow.decide(3, 3, null).action);

        if (fails > 0) {
            System.out.println("TAPFLOW_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("TAPFLOW_PASS");
    }
}

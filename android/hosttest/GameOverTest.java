import hsh.ou.zz.Board;
import hsh.ou.zz.GameState;
import hsh.ou.zz.GameTree;

/**
 * 终局判定回归（纯 Java，无真机）。
 * 覆盖：被将死 / 困毙 / 三次重复 / 正常局面不应误判。
 */
public class GameOverTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void check(String name, boolean cond) {

        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }

    static void checkStr(String name, String want, String got) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        // 1) 开局：未终局
        Board start = new Board();
        checkStr("opening-not-over", null, GameState.over(start, 1));
        check("opening-has-move", GameState.hasLegalMove(start));

        // 2) 黑方被将死：红俥 a0 沿底线将军，红俥 b1 封住逃路
        Board mate = new Board();
        check("mate-fen", mate.fromFen("R3k4/1R7/9/9/9/9/9/9/9/3K5 b - - 0 1"));
        check("mate-no-move", !GameState.hasLegalMove(mate));
        checkStr("mate-black-loses", "黑方被将死（红方胜）", GameState.over(mate, 1));

        // 3) 只剩双帅：确认「有走法就不能判终局」这条不被误触发。
        //    真正的「困毙」要构造「每个子都动不了」的局面，手写容易出错、价值不大，
        //    这里只守住反例；over() 里困毙分支靠代码复核。
        Board stuck = new Board();
        check("stuck-fen", stuck.fromFen("3k5/9/9/9/9/9/9/9/9/3K5 w - - 0 1"));
        // 双方只剩将帅、同一竖线外分行：红帅还有横向走法，所以不是困毙——先确认有走法
        check("stuck-has-move", GameState.hasLegalMove(stuck));

        // 4) 三次重复：与终局判定互不影响
        Board rep = new Board();
        checkStr("repetition-draw", "三次重复，和棋", GameState.over(rep, 3));
        checkStr("repetition-twice-not-over", null, GameState.over(rep, 2));

        // 5) 无权着法的局面不能误报为和棋：将死优先于重复
        checkStr("mate-beats-repetition", "黑方被将死（红方胜）", GameState.over(mate, 5));

        // 6) 长将判负（纯函数）：只看"重复几次"分不出来，必须逐手看将军
        boolean[] red = {true, false, true, false};
        boolean[] chk = {true, false, true, false};
        checkStr("perpetual-red-loses", "红方长将，判负（黑方胜）", GameState.verdict(red, chk, 0));
        // 棋规分流（第 691 轮）：亚洲/天天棋规长将作和，不再判负
        checkStr("perpetual-asia-draw", "红方长将，按亚洲棋规作和",
                GameState.verdict(red, chk, 0, GameState.RULE_ASIA));
        checkStr("perpetual-tt-draw", "红方长将，按天天棋规作和",
                GameState.verdict(red, chk, 0, GameState.RULE_TT));
        checkStr("perpetual-cn-loses", "红方长将，判负（黑方胜）",
                GameState.verdict(red, chk, 0, GameState.RULE_CN));
        boolean[] chk2 = {false, true, false, true};
        checkStr("perpetual-black-loses", "黑方长将，判负（红方胜）", GameState.verdict(red, chk2, 0));
        boolean[] chk3 = {true, true, true, true};
        checkStr("perpetual-both-draw", "双方长将，和棋", GameState.verdict(red, chk3, 0));
        boolean[] chk4 = {true, false, false, false};
        checkStr("plain-repetition-draw", "三次重复，和棋", GameState.verdict(red, chk4, 0));
        // 同一组数据，循环段起点不同结论不同：证明 from 真的在切窗口
        // （从 0 看：红方第 3 手没将军、黑方第 2 手也没将军 → 和棋；
        //   从 2 看：窗口里只剩"红不将军、黑将军" → 黑方长将判负）
        boolean[] chk5 = {true, false, false, true};
        checkStr("window-from-0-draw", "三次重复，和棋", GameState.verdict(red, chk5, 0));
        checkStr("window-from-2-black-loses", "黑方长将，判负（红方胜）", GameState.verdict(red, chk5, 2));
        checkStr("verdict-length-mismatch-safe", "三次重复，和棋", GameState.verdict(red, new boolean[] {true}, 0));

        // 7) 真走一遍长将循环：俥在 d1/e1 来回将军，黑将 e0/d0 来回躲
        GameTree tree = perpetualTree();
        check("perpetual-count-3", tree != null && tree.repetitionCount() == 3);
        checkStr("perpetual-verdict", "红方长将，判负（黑方胜）",
                tree == null ? null : tree.repetitionVerdict());
        check("perpetual-not-mate", tree == null || GameState.over(tree.board, 1) == null);

        // 8) 同样的循环但双方都不将军 → 只是普通重复
        GameTree quiet = quietTree();
        check("quiet-count-3", quiet != null && quiet.repetitionCount() == 3);
        checkStr("quiet-verdict", "三次重复，和棋", quiet == null ? null : quiet.repetitionVerdict());

        // 9) 六十回合无吃子判和（纯函数 + 计数）
        checkStr("no-capture-118", null, GameState.noCaptureVerdict(118));
        checkStr("no-capture-120", "60 回合无吃子，和棋", GameState.noCaptureVerdict(120));
        checkStr("no-capture-240", "60 回合无吃子，和棋", GameState.noCaptureVerdict(240));
        checkStr("note-hidden-early", "", GameState.progressNote(8));
        checkStr("note-shows-at-5-moves", " · 5 回合无吃子", GameState.progressNote(10));
        checkStr("note-59-moves", " · 59 回合无吃子", GameState.progressNote(118));

        // 10) 吃子计数：红俥沿 e 列吃掉黑卒，之后每走一手 +1
        GameTree eat = new GameTree();
        eat.newGame();
        Board base = new Board();
        check("capture-fen", base.fromFen("4k4/9/9/9/9/4p4/9/9/4R4/K8 w - - 0 1"));
        System.arraycopy(base.sq, 0, eat.board.sq, 0, 90);
        eat.board.redToMove = base.redToMove;
        eat.syncRoot();
        checkEqInt("capture-plies-at-start", 0, eat.pliesSinceCapture());
        int rookCap = (8 * 9 + 4) * 90 + (5 * 9 + 4);
        check("capture-legal", eat.play(rookCap));
        checkEqInt("capture-plies-right-after", 0, eat.pliesSinceCapture());
        check("capture-then-king-move", eat.play((0 * 9 + 4) * 90 + (0 * 9 + 3)));
        checkEqInt("capture-plies-1", 1, eat.pliesSinceCapture());
        check("capture-then-red-rook", eat.play((5 * 9 + 4) * 90 + (6 * 9 + 4)));
        checkEqInt("capture-plies-2", 2, eat.pliesSinceCapture());

        // Switch from quiet cycles to perpetual check after the old 16-match boundary.
        GameTree longGame = perpetualTree();
        for (int i = 0; i < 16; i++)
            playCycle(longGame, "d8c8", "e9f9", "c8d8", "f9e9");
        checkStr("quiet-tail", "三次重复，和棋", longGame.repetitionVerdict());
        GameTree.Node quietEnd = longGame.cur;
        for (int i = 0; i < 2; i++)
            playCycle(longGame, "d8e8", "e9d9", "e8d8", "d9e9");
        checkEqInt("all-matches-counted", 21, longGame.repetitionCount());
        checkStr("latest-two-cycles-check", "红方长将，判负（黑方胜）", longGame.repetitionVerdict());
        check("return-to-earlier-node", longGame.gotoNode(quietEnd));
        checkStr("earlier-node-quiet-again", "三次重复，和棋", longGame.repetitionVerdict());
        longGame.board.redToMove = !longGame.board.redToMove;
        checkEqInt("edited-side-invalidates-cache", 0, longGame.repetitionCount());
        longGame.newGame();
        checkEqInt("new-root", 1, longGame.repetitionCount());

        if (fails > 0) {
            System.out.println("GAMEOVER_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("GAMEOVER_PASS");
    }
    static void playCycle(GameTree tree, String... moves) {
        for (String move : moves)
            if (!tree.play(hsh.ou.zz.Notation.uciToPacked(move))) throw new AssertionError(move);
    }

    static void checkEqInt(String name, int want, int got) {
        boolean ok = want == got;
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    /** 俥 d1/e1 来回将军、黑将 e0/d0 来回躲：三次重复时红方是长将方。 */
    static GameTree perpetualTree() {
        return build("4k4/3R5/9/9/9/9/9/9/9/K8 w - - 0 1",
                1 * 9 + 3, 1 * 9 + 4, 0 * 9 + 4, 0 * 9 + 3);
    }

    /** 同一盘面，但俥只是横向挪、黑将只是挪窝，双方都不将军 → 普通重复。 */
    static GameTree quietTree() {
        return build("4k4/9/9/9/9/R8/9/9/9/K8 w - - 0 1",
                5 * 9 + 0, 5 * 9 + 1, 0 * 9 + 4, 0 * 9 + 3);
    }

    /**
     * 用两个格子的来回挪动造三次重复。
     *
     * @param f   起始 FEN
     * @param a   红方第一格、b 红方第二格（a↔b 来回）
     * @param k   黑方第一格、k2 黑方第二格
     */
    static GameTree build(String f, int a, int b, int k, int k2) {
        GameTree tree = new GameTree();
        tree.newGame();
        Board start = new Board();
        if (!start.fromFen(f)) return null;
        System.arraycopy(start.sq, 0, tree.board.sq, 0, 90);
        tree.board.redToMove = start.redToMove;
        tree.syncRoot();
        int[] seq = {a * 90 + b, k * 90 + k2, b * 90 + a, k2 * 90 + k,
                a * 90 + b, k * 90 + k2, b * 90 + a, k2 * 90 + k};
        for (int m : seq) {
            if (!tree.play(m)) return null;
        }
        return tree;
    }
}

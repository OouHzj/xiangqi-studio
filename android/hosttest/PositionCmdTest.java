import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.PositionCmd;

/**
 * UCI {@code position} 命令解析闸门。
 *
 * <p>为什么会专门给这个写测试：真机上抓到过分析面板里出现「?」候选、三条候选分数一模一样、
 * 走子方还是上一手。直接原因是迟到的引擎输出套到了新局面（已在上层用局面世代修掉），
 * 但同一条链路上还有一个隐患：上层曾经把**当前局面 FEN + 全局着法串**一起发给引擎，
 * 而解析端当时只判断"起点有子"就闷头重放。正常对局里第一手通常正好非法（起点已空）所以没炸，
 * 一旦着法串里出现"回到原位"的棋，重放就会真的把盘面改成另一个局面。这里把规则钉死。
 */
public class PositionCmdTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void check(String name, boolean cond) {

        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    static int p(String uci) {
        return Notation.uciToPacked(uci);
    }

    static Board replay(String... moves) {
        Board b = new Board();
        for (String m : moves) b.make(p(m));
        return b;
    }

    public static void main(String[] args) {
        // 1) startpos
        Board b = PositionCmd.parse("position startpos");
        check("startpos-parsed", b != null);
        checkEq("startpos-fen", PositionCmd.START_FEN, b == null ? null : b.fen());

        // 2) startpos + moves：两步都合法，应当都应用
        int[] applied = new int[1];
        b = PositionCmd.parse("position startpos moves h2e2 h9g7", applied);
        check("startpos-moves-parsed", b != null);
        checkEq("startpos-moves-applied", 2, applied[0]);
        checkEq("startpos-moves-board", replay("h2e2", "h9g7").fen(), b == null ? null : b.fen());

        // 3) 当前局面 FEN + 全局着法串（原来上层的错发法）。
        //    构造一串"走出去又走回来"的棋：4 步之后盘面回到开局、轮到红走。
        //    此时再重放前两步 h2e2 h9g7 都是合法的 —— 于是盘面真的被改了。这正是隐患的形状。
        Board back = replay("h2e2", "h9g7", "e2h2", "g7h9");
        String mid = back.fen();
        checkEq("round-trip-back-to-start", PositionCmd.START_FEN, mid);
        int[] ap2 = new int[1];
        Board wrong = PositionCmd.parse("position fen " + mid + " moves h2e2 h9g7", ap2);
        check("double-apply-parsed", wrong != null);
        checkEq("double-apply-applies-both", 2, ap2[0]);
        check("double-apply-changes-board", wrong != null && !mid.equals(wrong.fen()));

        // 4) 只给 FEN（修好之后上层就是这么发的）：局面必须原样
        int[] ap3 = new int[1];
        Board plain = PositionCmd.parse("position fen " + mid, ap3);
        checkEq("fen-only-keeps-board", mid, plain == null ? null : plain.fen());
        checkEq("fen-only-applies-nothing", 0, ap3[0]);

        // 5) 非法/垃圾命令不能把局面搞坏：返回 null，调用方保持原样
        check("garbage-returns-null", PositionCmd.parse("position fen 这不是FEN") == null);
        check("empty-returns-null", PositionCmd.parse("position") == null);
        check("null-returns-null", PositionCmd.parse(null) == null);
        check("unknown-verb-returns-null", PositionCmd.parse("ucinewgame") == null);

        // 6) moves 里混入非法着法：合法前缀保留，后面的全部不应用
        int[] ap4 = new int[1];
        Board prefix = PositionCmd.parse("position startpos moves h2e2 z9z8 h9g7", ap4);
        checkEq("illegal-mid-stops", 1, ap4[0]);
        checkEq("illegal-mid-keeps-prefix", replay("h2e2").fen(), prefix == null ? null : prefix.fen());

        // 7) 普通对局里第一手通常已经非法（起点空 / 走子方不对）——那就一步也不该应用
        int[] ap5 = new int[1];
        Board midNoop = PositionCmd.parse("position fen " + mid + " moves a0b1", ap5);
        checkEq("illegal-first-applies-nothing", 0, ap5[0]);
        checkEq("illegal-first-keeps-board", mid, midNoop == null ? null : midNoop.fen());

        if (fails > 0) {
            System.out.println("POSITIONCMD_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("POSITIONCMD_PASS");
    }
}

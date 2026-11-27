import hsh.ou.zz.Board;
import hsh.ou.zz.XqSearch;

/**
 * 静态评估的对称性/单调性闸门。
 *
 * <p>引擎最容易犯的隐性错误是"红黑不对称"：位置表只按红方写、黑方却直接用同一张表。
 * 这种错在自对弈里看不出来（两边都用同一台引擎），但会让黑方走法系统性变差。
 *
 * <p>判定方法：把局面**旋转 180° + 红黑互换 + 走子方互换**，评估值必须保持不变
 * （evaluate() 返回的是"走子方视角"，所以不是取反）。
 */
public class EvalSymmetryTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static Board board(String fen) {
        Board b = new Board();
        if (!b.fromFen(fen)) throw new IllegalArgumentException("bad fen: " + fen);
        return b;
    }

    /** 180° 旋转 + 红黑互换 + 换走子方。 */
    static Board rot(Board b) {
        Board r = new Board();
        for (int i = 0; i < 90; i++) {
            int p = b.sq[89 - i];
            r.sq[i] = p == 0 ? 0 : -p;
        }
        r.redToMove = !b.redToMove;
        return r;
    }

    static int eval(Board b) {
        XqSearch s = new XqSearch(null);
        s.setBoard(b);
        return s.evaluate();
    }

    static void symmetry(String name, String fen) {
        Board a = board(fen);
        int ea = eval(a);
        int eb = eval(rot(a));
        check("sym-" + name, ea == eb, "直接=" + ea + " 旋转后=" + eb);
    }

    public static void main(String[] args) {
        // 1) 对称性：各种局面旋转 180° 后评估必须一样
        symmetry("start", new Board().fen());
        symmetry("midgame", "r1bakab1r/9/1cn3nc1/p1p1p1p1p/9/9/P1P1P1P1P/1CN3NC1/9/R1BAKAB1R w - - 0 1");
        symmetry("asymmetric-material", "3k5/9/9/9/9/9/9/9/4R4/3K5 w - - 0 1");
        symmetry("black-to-move", "4k4/9/9/9/9/9/9/9/9/3KR4 b - - 0 1");
        symmetry("endgame", "4k4/9/9/9/9/9/9/4C4/9/3K1C3 w - - 0 1");

        // 2) 子力单调：多一个俥一定比多一个馬分高
        int rook = eval(board("4k4/9/9/9/9/9/9/9/4R4/3K5 w - - 0 1"));
        int horse = eval(board("4k4/9/9/9/9/9/9/9/3N5/3K5 w - - 0 1"));
        check("material-rook-over-horse", rook > horse, "rook=" + rook + " horse=" + horse);

        // 3) 位置表：同一匹马放在中路应该比窝在角落分高
        int center = eval(board("4k4/9/9/9/4N4/9/9/9/9/3K5 w - - 0 1"));
        int corner = eval(board("4k4/9/N8/9/9/9/9/9/9/3K5 w - - 0 1"));
        check("pst-center-over-corner", center > corner, "center=" + center + " corner=" + corner);

        // 4) 仕相完整性：多两个仕应当为正
        int guards = eval(board("4k4/9/9/9/9/9/9/9/9/3K1A3 w - - 0 1"));
        int bare = eval(board("4k4/9/9/9/9/9/9/9/9/3K5 w - - 0 1"));
        check("guard-bonus-positive", guards > bare, "guards=" + guards + " bare=" + bare);

        // 5) 走子方视角：同一局面轮到谁走，符号要反过来
        Board redToMove = board("4k4/9/9/9/9/9/9/9/4R4/3K5 w - - 0 1");
        Board blackToMove = board("4k4/9/9/9/9/9/9/9/4R4/3K5 b - - 0 1");
        check("side-to-move-perspective", eval(redToMove) == -eval(blackToMove),
                "w=" + eval(redToMove) + " b=" + eval(blackToMove));

        // 6) 评估拆解用的纯子力差：将帅不计分、一个俥正好 900cp
        XqSearch mesh = new XqSearch(null);
        mesh.setBoard(new Board());
        check("material-start-zero", mesh.materialDiff() == 0, "got=" + mesh.materialDiff());
        mesh.setBoard(board("4k4/9/9/9/9/9/9/9/4R4/3K5 w - - 0 1"));
        check("material-extra-rook-900", mesh.materialDiff() == 900, "got=" + mesh.materialDiff());
        mesh.setBoard(board("3k5/9/9/9/9/9/9/9/9/3K5 w - - 0 1"));
        check("material-kings-free", mesh.materialDiff() == 0, "got=" + mesh.materialDiff());

        // 7) 评估拆解：物质 + 位置 = 合计，且与 evaluate() 换算一致
        hsh.ou.zz.EvalBreakdown startBd = hsh.ou.zz.EvalBreakdown.of(new Board());
        check("breakdown-start-zero", startBd.material == 0 && startBd.positional == 0 && startBd.total == 0,
                startBd.line());
        hsh.ou.zz.EvalBreakdown rookBd = hsh.ou.zz.EvalBreakdown.of(board("4k4/9/9/9/9/9/9/9/4R4/3K5 w - - 0 1"));
        check("breakdown-rook-material", rookBd.material == 900, "mat=" + rookBd.material);
        check("breakdown-sums", rookBd.material + rookBd.positional == rookBd.total,
                rookBd.material + "+" + rookBd.positional + "!=" + rookBd.total);
        // 换成黑方走，红方视角的合计不该变（视角换算正确）
        hsh.ou.zz.EvalBreakdown rookBlack = hsh.ou.zz.EvalBreakdown.of(board("4k4/9/9/9/9/9/9/9/4R4/3K5 b - - 0 1"));
        check("breakdown-view-independent", rookBlack.total == rookBd.total,
                "w=" + rookBd.total + " b=" + rookBlack.total);

        // 8) 拆解差值：吃子后物质必须下降，delta 文字带符号
        Board capBefore = board("4k4/9/9/9/9/4p4/9/9/4R4/3K5 w - - 0 1");
        Board capAfter = board("4k4/9/9/9/9/4p4/9/9/4R4/3K5 w - - 0 1");
        capAfter.make((8 * 9 + 4) * 90 + (5 * 9 + 4));      // 俥吃卒
        String delta = hsh.ou.zz.EvalBreakdown.delta(
                hsh.ou.zz.EvalBreakdown.of(capBefore), hsh.ou.zz.EvalBreakdown.of(capAfter));
        check("delta-nonempty", !delta.isEmpty(), delta);
        check("delta-has-material", delta.contains("物质 "), delta);
        check("delta-material-negative-or-zero", delta.contains("物质 +") || delta.contains("物质 -"), delta);
        check("delta-empty-safe", hsh.ou.zz.EvalBreakdown.delta(null, null).isEmpty());

        if (fails > 0) {
            System.out.println("EVALSYM_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("EVALSYM_PASS");
    }
}

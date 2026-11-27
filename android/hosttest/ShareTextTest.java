import hsh.ou.zz.ShareText;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 分享文本闸门：人能读、FEN 可粘、着法编号正确。 */
public class ShareTextTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = java.util.Objects.equals(want, got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "\n  want=" + want + "\n  got =" + got));
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        // 1) 开局无着法
        String t0 = ShareText.build(0, true, "4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1",
                new ArrayList<String>(), "");
        check("header", t0.startsWith("【象棋分析】第 0 步 · 红方走"), t0);
        check("fen-line", t0.contains("FEN 4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1"), t0);
        check("no-moves-line", !t0.contains("着法"), t0);
        check("no-eval-line", !t0.contains("引擎 "), t0);

        // 2) 两着：编号与空格
        checkEq("moves-2", "1. 炮二平五 马8进7",
                ShareText.movesLine(Arrays.asList("炮二平五", "马8进7")));
        // 3) 三着：第二回合只有一个着法
        checkEq("moves-3", "1. 炮二平五 马8进7 2. 兵七进一",
                ShareText.movesLine(Arrays.asList("炮二平五", "马8进7", "兵七进一")));
        // 4) 空/单着/空元素
        checkEq("moves-empty", "", ShareText.movesLine(new ArrayList<String>()));
        checkEq("moves-null", "", ShareText.movesLine(null));
        checkEq("moves-one", "1. 炮二平五", ShareText.movesLine(Arrays.asList("炮二平五")));

        // 5) 完整文本包含引擎评估
        List<String> sans = new ArrayList<>(Arrays.asList("炮二平五", "马8进7"));
        String t1 = ShareText.build(2, false,
                "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1",
                sans, "+0.12（深 9）");
        check("full-has-moves", t1.contains("着法 1. 炮二平五 马8进7"), t1);
        check("full-has-eval", t1.contains("引擎 +0.12（深 9）"), t1);
        check("full-black-to-move", t1.contains("· 黑方走"), t1);

        // 末尾那句"本 App 能直接打开"的说明必须在（对方看到才知道怎么回传）
        check("footer-present", t1.endsWith(hsh.ou.zz.ShareText.FOOTER), t1);
        check("footer-on-empty", t0.endsWith(hsh.ou.zz.ShareText.FOOTER), t0);
        check("footer-hint", hsh.ou.zz.ShareText.FOOTER.contains(".hsh"), hsh.ou.zz.ShareText.FOOTER);

        // 端到端：三手局面下，分享文本与报告标题都必须写"3 手"，不能少一
        hsh.ou.zz.GameTree t3 = new hsh.ou.zz.GameTree();
        t3.play(hsh.ou.zz.Notation.uciToPacked("h2e2"));
        t3.play(hsh.ou.zz.Notation.uciToPacked("h9g7"));
        t3.play(hsh.ou.zz.Notation.uciToPacked("b0c2"));
        checkEq("e2e-plies", 3, t3.plies());   // 现在 checkEq 收 Object，int 也能直接比
        String share = ShareText.build(t3.plies(), t3.board.redToMove, t3.board.fen(),
                Arrays.asList("炮二平五", "马8进7", "马二进三"), "+0.12（深 8）");
        check("e2e-share-plies", share.startsWith("【象棋分析】第 3 步"), share);
        String header = hsh.ou.zz.ReportHeader.describe("2026-11-04 04:30", t3.plies(),
                t3.board.redToMove, "内置引擎", t3.board.fen(), 8, 1200);
        check("e2e-header-plies", header.contains("3 手"), header);

        if (fails > 0) {
            System.out.println("SHARETEXT_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("SHARETEXT_PASS");
    }
}

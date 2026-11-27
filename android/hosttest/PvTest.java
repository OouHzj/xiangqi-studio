import hsh.ou.zz.Board;
import hsh.ou.zz.GameTree;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;
import java.util.ArrayList;
import java.util.List;

/**
 * 主变（PV）闸门。
 *
 * <p>PV 是从置换表顺着读出来的，TT 里可能缺环、可能有过期着法。所以这里的核心断言不是
 * "PV 要够长"，而是**PV 里每一步在真实棋盘上都必须能走下去**——宁可短，不可假。
 * 之前界面只显示候选的第一手，正是因为没有这条逐手校验，不敢往下走。
 */
public class PvTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) {
        String start = new Board().fen();
        String[] fens = {
                start,
                "r1bakab1r/9/1cn3nc1/p1p1p1p1p/9/9/P1P1P1P1P/1CN3NC1/9/R1BAKAB1R w - - 0 1",
                "4k4/9/9/9/9/4p4/9/9/4R4/K8 w - - 0 1",
        };
        String[] names = {"开局", "中局", "残局"};
        int maxLen = 0;

        for (int k = 0; k < fens.length; k++) {
            XqSearch s = new XqSearch(null);
            s.setBoard(board(fens[k]));
            s.setMultiPv(3);
            XqSearch.Result r = s.searchSync(7, 120000L);

            String[] pv = s.principalVariation(0);
            boolean nonEmpty = pv.length >= 1;
            check("pv-nonempty-" + names[k], nonEmpty, "len=" + pv.length);
            if (nonEmpty) {
                check("pv-starts-with-best-" + names[k], pv[0].equals(r.best()), "pv0=" + pv[0] + " best=" + r.best());
            }

            // 逐手在真实棋盘上验证：任何一步不合法就说明 PV 是假的
            Board b = board(fens[k]);
            int walked = 0;
            for (String u : pv) {
                int packed = Notation.uciToPacked(u);
                if (packed <= 0 || !b.legal(packed)) break;
                b.make(packed);
                walked++;
            }
            check("pv-all-legal-" + names[k], walked == pv.length,
                    "walked=" + walked + " of " + pv.length);

            // PV 还要能真的落到树上（界面上"点第 N 步就跳过去"用的就是这条路径）
            GameTree tree = new GameTree();
            tree.newGame();
            Board root = board(fens[k]);
            System.arraycopy(root.sq, 0, tree.board.sq, 0, 90);
            tree.board.redToMove = root.redToMove;
            tree.syncRoot();
            List<Integer> seq = new ArrayList<>();
            for (String u : pv) seq.add(Notation.uciToPacked(u));
            int applied = tree.playAll(seq);
            check("pv-walkable-" + names[k], applied == pv.length,
                    "applied=" + applied + " of " + pv.length);
            maxLen = Math.max(maxLen, pv.length);

            // 第二条候选也要能出 PV（否则点第二行就是空的）
            String[] pv2 = s.principalVariation(1);
            Board b2 = board(fens[k]);
            boolean ok2 = true;
            for (String u : pv2) {
                int packed = Notation.uciToPacked(u);
                if (packed <= 0 || !b2.legal(packed)) { ok2 = false; break; }
                b2.make(packed);
            }
            check("pv-second-line-legal-" + names[k], ok2 && pv2.length >= 1, "len=" + pv2.length);
        }

        // 至少有一条能给到两步以上，否则"主变"这个功能等于没做
        check("pv-has-continuation", maxLen >= 2, "maxLen=" + maxLen);
        System.out.println("  最长主变=" + maxLen + " 步");

        if (fails > 0) {
            System.out.println("PV_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("PV_PASS");
    }

    static Board board(String fen) {
        Board b = new Board();
        b.fromFen(fen);
        return b;
    }
}

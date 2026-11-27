import hsh.ou.zz.Board;
import hsh.ou.zz.ChineseMove;
import hsh.ou.zz.Notation;

/** 中文着法解码回归：红/黑文件编号、进退平、马/相/仕斜走、前/后。 */
public class ChineseMoveTest {
    static int pass, fail;

    static void expect(Board b, String cn, String uci) {
        int mv = ChineseMove.find(b, cn);
        String got = mv == 0 ? "null" : Notation.packedToUci(mv);
        boolean ok = got.equals(uci);
        System.out.println((ok ? "  PASS " : "  FAIL ") + cn + " -> " + got + " (want " + uci + ")");
        if (ok) {
            pass++;
            b.make(mv);
        } else {
            fail++;
        }
    }

    static void check(String name, boolean ok) {
        System.out.println((ok ? "  PASS " : "  FAIL ") + name);
        if (ok) pass++; else fail++;
    }

    public static void main(String[] args) {
        Board b = new Board();
        expect(b, "炮二平五", "h2e2");

        Board b2 = new Board();
        expect(b2, "马八进七", "b0c2");
        Board b3 = new Board();
        expect(b3, "马二进三", "h0g2");
        Board b4 = new Board();
        expect(b4, "兵七进一", "c3c4");
        Board b5 = new Board();
        expect(b5, "相三进五", "g0e2");
        Board b6 = new Board();
        expect(b6, "仕六进五", "d0e1");

        Board b7 = new Board();
        b7.redToMove = false;
        expect(b7, "马8进7", "h9g7");
        Board b8 = new Board();
        b8.redToMove = false;
        expect(b8, "卒3进1", "c6c5");
        Board b9 = new Board();
        b9.redToMove = false;
        expect(b9, "炮8平5", "h7e7");

        // 车一平二：先把红方 h0 的马移开
        Board b10 = new Board();
        b10.sq[9 * 9 + 7] = 0;
        expect(b10, "车一平二", "i0h0");
        // 车9平8：先把黑方 h9 的马移开
        Board b11 = new Board();
        b11.redToMove = false;
        b11.sq[0 * 9 + 7] = 0;
        expect(b11, "车9平8", "i9h9");
        // 帅五平六：先把 d0 的仕挪到 e1
        Board b12 = new Board();
        b12.sq[8 * 9 + 4] = b12.sq[9 * 9 + 3];
        b12.sq[9 * 9 + 3] = 0;
        expect(b12, "帅五平六", "e0d0");

        // 前/后：红方两车同列，前车 = rank 小的那个。
        Board p = new Board();
        p.sq[9 * 9 + 0] = Board.R;
        p.sq[5 * 9 + 0] = Board.R;
        p.sq[9 * 9 + 8] = Board.K;
        p.sq[0 * 9 + 4] = -Board.K;
        p.redToMove = true;
        int mv = ChineseMove.find(p, "前车进一");
        check("前车进一 找到合法着法", mv > 0);

        System.out.println();
        System.out.println(fail == 0 ? "CN_ALL_PASS " + pass : "CN_FAILED " + fail);
        if (fail > 0) System.exit(1);
    }
}

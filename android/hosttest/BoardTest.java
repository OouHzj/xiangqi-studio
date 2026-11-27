import hsh.ou.zz.Board;
import java.util.List;

public class BoardTest {
    static int fails = 0;
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void check(String name, boolean cond) {

        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }
    public static void main(String[] a) {
        Board b = new Board();
        check("初始 32 子", count(b) == 32);
        check("红炮在 file1/7 rank7", b.sq[64] == Board.C && b.sq[70] == Board.C);
        check("黑砲在 rank2", b.sq[19] == -Board.C && b.sq[25] == -Board.C);
        List<Integer> red = b.genMoves(true);
        check("开局红方走法数=44", red.size() == 44);
        int legal = 0;
        for (int m : red) if (b.legal(m)) legal++;
        check("开局红方合法走法=44", legal == 44);
        // 炮 b2-e2 (file1 rank7 -> file4 rank7)
        int mv = 64 * 90 + 67;
        check("炮 b2-e2 合法", b.legal(mv));
        b.make(mv);
        check("走子后轮到黑方", b.redToMove == false);
        check("e2 有红炮", b.sq[67] == Board.C && b.sq[64] == 0);
        // 瞬移非法：黑车 a9 -> e2 已被红炮占据? 现在轮到黑，黑车 0->67 非法
        check("车 a9-e2 非法(不可瞬移)", !b.legal(0 * 90 + 67));
        // 马走日 + 绊腿：红马 idx82(file1 rank9) 可去 file0 rank7? 被己方炮挡? 现在 rank7file1 空
        Board c = new Board();
        c.make(64 * 90 + 67); // 红炮移开，轮到黑
        // 黑马 idx1 合法目标含 rank2? 走 1 -> 18(file1 rank2)? 那是马脚被蹩? 马从(1,0)到(0,2): 腿(0,1)空 -> 合法
        check("黑马 1->18 合法", c.legal(1 * 90 + 18));
        check("黑马 1->20 合法", c.legal(1 * 90 + 20));
        // 红相在 (file2,rank9)=83，田字对角只有 (0,7)=63 与 (4,7)=67，象眼 (1,8)=72 / (3,8)=75
        Board d = new Board();
        check("红相 83->63 合法", d.legal(idx(83) * 90 + idx(63)));
        check("红相 83->67 合法", d.legal(idx(83) * 90 + idx(67)));
        check("红相 83->45 非法(非田字点)", !d.legal(idx(83) * 90 + idx(45)));
        // 象眼被占：仕(3,9)=84 的田字? 仕走斜一步只能到 (4,8)=76
        check("红仕 84->76 合法", d.legal(idx(84) * 90 + idx(76)));
        check("红仕 84->74 非法(出九宫)", !d.legal(idx(84) * 90 + idx(74)));
        // 兵第一步前进
        check("红兵 54->45 合法", d.legal(54 * 90 + 45));
        check("红兵 54->53 非法(未过河不能横)", !d.legal(54 * 90 + 53));
        // FEN 首行
        check("FEN 初始", d.fen().equals("rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1"));
        // 回归守卫：枚举合法目标不得改变棋盘（旧 bug 会把被吃子抹成空格）
        Board g = new Board();
        int[] before = g.sq.clone();
        for (int m : g.genMoves(true)) g.legal(m);
        boolean same = true;
        for (int i = 0; i < 90; i++) if (before[i] != g.sq[i]) same = false;
        check("枚举目标后棋盘不变(子力守恒)", same);
        check("枚举后仍 32 子", count(g) == 32);
        System.out.println(fails == 0 ? "ALL_PASS" : ("FAILS=" + fails));
    }
    static int idx(int i) { return i; }
    static int count(Board b) { int n = 0; for (int i = 0; i < 90; i++) if (b.sq[i] != 0) n++; return n; }
}

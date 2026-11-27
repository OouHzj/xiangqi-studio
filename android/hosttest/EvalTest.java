import hsh.ou.zz.Board;
import hsh.ou.zz.XqSearch;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 评估函数回归：
 * 1) 开局对称局面评估必须正好是 0；
 * 2) 把局面上下翻转 + 红黑互换 + 换边，评估值必须不变（这一步专门抓位置表镜像写错的问题）。
 */
public class EvalTest {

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
        boolean ok = java.util.Objects.equals(want, got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    /** 上下翻转（rank -> 9-rank）+ 红黑互换 + 换边。 */
    static Board mirror(Board b) {
        Board m = new Board();
        java.util.Arrays.fill(m.sq, 0);
        for (int i = 0; i < 90; i++) {
            int f = i % 9, r = i / 9;
            int j = (9 - r) * 9 + f;
            m.sq[j] = -b.sq[i];
        }
        m.redToMove = !b.redToMove;
        return m;
    }

    public static void main(String[] args) {
        XqSearch e = new XqSearch(null);

        // 1) 开局必须评估为 0
        Board start = new Board();
        e.setBoard(start);
        checkEq("start-eval-zero", 0, e.evaluate());

        // 2) 镜像不变性：随机走 200 步，每一步都验
        Board b = new Board();
        Random rnd = new Random(20261104L);
        int checked = 0;
        int bad = 0;
        int badBlack = 0;
        String firstBad = "";
        for (int step = 0; step < 200; step++) {
            e.setBoard(b);
            int ev = e.evaluate();

            Board m = mirror(b);
            e.setBoard(m);
            int evm = e.evaluate();
            checked++;
            if (ev != evm) {
                bad++;
                if (firstBad.isEmpty()) {
                    firstBad = "step=" + step + " red=" + ev + " mirror=" + evm;
                }
            }

            // 单独再验一次“红方视角估分”对黑方也一致（evaluate 已经换过边，这里验黑方起点）
            if (step == 0) {
                Board startB = new Board();
                startB.redToMove = false;
                e.setBoard(startB);
                if (e.evaluate() != 0) badBlack++;
            }

            List<Integer> legal = new ArrayList<>();
            for (int mv : b.genMoves(b.redToMove)) if (b.legal(mv)) legal.add(mv);
            if (legal.isEmpty()) {
                b = new Board();
                continue;
            }
            b.make(legal.get(rnd.nextInt(legal.size())));
        }
        checkEq("mirror-positions-checked", 200, checked);
        checkEq("mirror-eval-mismatch", 0, bad);
        checkEq("start-eval-zero-black-to-move", 0, badBlack);
        if (!firstBad.isEmpty()) System.out.println("  first mismatch: " + firstBad);

        // 3) 子力单调性：红多一个车，评估必须明显为正（红先）
        Board up = new Board();
        up.sq[0] = 0;   // 抹掉黑方 a9 的车
        e.setBoard(up);
        check("rook-up-positive", e.evaluate() > 800);
        System.out.println("  rook-up eval = " + e.evaluate());

        if (fails > 0) {
            System.out.println("EVAL_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("EVAL_PASS");
    }
}

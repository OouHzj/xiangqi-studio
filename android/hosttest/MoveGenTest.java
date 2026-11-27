import hsh.ou.zz.Board;

import java.util.List;
import java.util.Random;

/**
 * 着法生成回归：`genMoves()`（List，UI 用）与 `genMovesInto()`（int[]，搜索用）
 * 必须在**顺序和内容上完全一致**，否则搜索与界面看到的是两盘棋。
 * 同时校验：无重复、不超上限、每个伪合法着法都能被 legal() 正确判定。
 */
public class MoveGenTest {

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

    public static void main(String[] args) {
        int[] buf = new int[Board.MAX_MOVES + 32];
        Board b = new Board();
        Random rnd = new Random(20261103L);

        int compared = 0;
        int mismatched = 0;
        int dupes = 0;
        int overflow = 0;
        int illegalSanity = 0;
        String firstBad = "";

        for (int step = 0; step < 400; step++) {
            {
                boolean red = b.redToMove;
                List<Integer> list = b.genMoves(red);
                int n = b.genMovesInto(red, buf);
                compared++;
                if (n > Board.MAX_MOVES) overflow++;
                if (list.size() != n) {
                    mismatched++;
                    if (firstBad.isEmpty()) firstBad = "size step=" + step + " list=" + list.size() + " arr=" + n;
                    continue;
                }
                for (int i = 0; i < n; i++) {
                    if (!list.get(i).equals(buf[i])) {
                        mismatched++;
                        if (firstBad.isEmpty()) firstBad = "order step=" + step + " i=" + i
                                + " list=" + list.get(i) + " arr=" + buf[i];
                        break;
                    }
                }
                // 重复检测
                java.util.HashSet<Integer> seen = new java.util.HashSet<>();
                for (int i = 0; i < n; i++) if (!seen.add(buf[i])) { dupes++; break; }
            }

            // 随机走一步，让局面往前走
            List<Integer> legal = new java.util.ArrayList<>();
            for (int m : b.genMoves(b.redToMove)) if (b.legal(m)) legal.add(m);
            if (legal.isEmpty()) {
                b = new Board();
                continue;
            }
            b.make(legal.get(rnd.nextInt(legal.size())));
        }

        // 开局专用断言：44 个伪合法着法，全部合法
        Board s = new Board();
        checkEq("start-gen-count", 44, s.genMovesInto(true, buf));
        int legalStart = 0;
        for (int i = 0; i < 44; i++) if (s.legal(buf[i])) legalStart++;
        checkEq("start-all-legal", 44, legalStart);

        // 缓冲区偏移版本：写在第 100 槽，不能碰前面的数据
        int[] off = new int[512];
        java.util.Arrays.fill(off, -7);
        Board s2 = new Board();
        int cnt = s2.genMovesInto(true, off, 100, 100 + Board.MAX_MOVES);
        boolean untouched = true;
        for (int i = 0; i < 100; i++) if (off[i] != -7) { untouched = false; break; }
        checkEq("offset-count", 44, cnt);
        check("offset-head-untouched", untouched);
        check("offset-content", off[100] == s2.genMoves(true).get(0));

        checkEq("positions-compared", 400, compared);
        checkEq("mismatched", 0, mismatched);
        checkEq("duplicates", 0, dupes);
        checkEq("overflow", 0, overflow);
        if (!firstBad.isEmpty()) System.out.println("  first problem: " + firstBad);

        if (fails > 0) {
            System.out.println("MOVEGEN_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("MOVEGEN_PASS");
    }
}

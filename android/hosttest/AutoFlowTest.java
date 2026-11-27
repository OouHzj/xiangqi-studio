import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.connect.AutoFlow;

import java.util.Arrays;

/** 宿主机回归：连续自动的落子确认与对手应答检测（AutoFlow）。 */
public class AutoFlowTest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) pass++; else fail++;
    }

    static int[] sq(Board b) {
        int[] a = new int[90];
        System.arraycopy(b.sq, 0, a, 0, 90);
        return a;
    }

    static Board copy(Board b) {
        Board c = new Board();
        System.arraycopy(b.sq, 0, c.sq, 0, 90);
        c.redToMove = b.redToMove;
        return c;
    }

    static int packed(String uci) {
        return Notation.uciToPacked(uci);
    }

    public static void main(String[] args) {
        Board start = new Board();
        int[] before = sq(start);
        check("red-at-bottom orientation", AutoFlow.orientation(before) == 1);
        int[] flipped = new int[90];
        for (int i = 0; i < 90; i++) flipped[i] = before[89 - i];
        check("red-at-top orientation", AutoFlow.orientation(flipped) == -1);
        flipped[85] = 0;
        check("orientation needs both kings", AutoFlow.orientation(flipped) == 0);

        // 1. 红炮二平五落地
        int h2e2 = packed("h2e2");
        Board afterRed = copy(start);
        afterRed.make(h2e2);
        check("landed h2e2", AutoFlow.landed(h2e2, afterRed.sq, before));

        // 2. 动画中间帧：起点还没空
        int[] anim = before.clone();
        anim[70] = Board.C;              // 起点仍有炮
        anim[67] = Board.C;              // 终点也出现炮
        check("mid-animation not landed", !AutoFlow.landed(h2e2, anim, before));

        // 3. 终点不是刚才那枚子
        int[] wrong = before.clone();
        wrong[70] = 0;
        wrong[67] = Board.N;
        check("wrong piece not landed", !AutoFlow.landed(h2e2, wrong, before));

        // 4. 黑方马8进7 是对 h2e2 的合法应答
        int h9g7 = packed("h9g7");
        Board afterBlack = copy(afterRed);
        afterBlack.make(h9g7);
        check("isReply h9g7", AutoFlow.isReply(afterRed.sq, afterBlack.sq, false));

        // 5. 红方先走也算应答（对手执红时）
        check("isReply red side", AutoFlow.isReply(before, afterRed.sq, true));

        // 6. 乱改一个格子不算应答
        int[] junk = afterRed.sq.clone();
        junk[40] = Board.R;
        check("junk rejected", !AutoFlow.isReply(afterRed.sq, junk, false));

        // 7. 动画中间帧不算应答
        int[] mid = afterRed.sq.clone();
        mid[7] = -Board.N;
        mid[15] = -Board.N;
        check("reply mid-animation rejected", !AutoFlow.isReply(afterRed.sq, mid, false));

        // 8. 炮打马（隔黑炮）：h2h9，落点应是红炮，黑马消失
        int h2h9 = packed("h2h9");
        Board cap = copy(start);
        cap.make(h2h9);
        check("landed capture h2h9", AutoFlow.landed(h2h9, cap.sq, before));
        check("capture target is red cannon", cap.sq[7] == Board.C);
        check("capture screen still black cannon", cap.sq[25] == -Board.C);

        // 9. 少一个子但没有任何合法着法能到达
        int[] vanish = before.clone();
        vanish[70] = 0;
        check("vanish rejected", !AutoFlow.isReply(before, vanish, true));

        int[] dropped = afterRed.sq.clone();
        dropped[67] = 0;
        check("missing target needs pixel evidence", !AutoFlow.landed(h2e2, dropped, before));
        check("changed obscured target confirms", AutoFlow.landed(h2e2, dropped, before, true));
        check("target animation alone cannot confirm", !AutoFlow.landed(h2e2, anim, before, true));

        // 补全两枚与着法无关的漏认棋子，落点仍要有证据。
        int[] blackLoose = afterBlack.sq.clone();
        blackLoose[0] = 0;
        blackLoose[1] = 0;
        int[] fixed = AutoFlow.matchReply(afterRed.sq, blackLoose, false, 3);
        check("matchReply repairs 2 missing", fixed != null && Arrays.equals(fixed, afterBlack.sq));

        // 12. 精确版不接受漏认
        check("isReply still exact", !AutoFlow.isReply(afterRed.sq, blackLoose, false));
        int[] hiddenReply = afterBlack.sq.clone();
        hiddenReply[24] = 0;
        check("missing reply target cannot choose a move",
                AutoFlow.matchReply(afterRed.sq, hiddenReply, false, 3) == null);

        // 13. 多出 1 个子可容忍（起点小十字常被误认），多出 2 个不行
        int[] one = afterBlack.sq.clone();
        one[40] = Board.R;
        check("one extra tolerated", AutoFlow.matchReply(afterRed.sq, one, false, 3) != null);
        int[] two = one.clone();
        two[41] = Board.R;
        check("two extra rejected", AutoFlow.matchReply(afterRed.sq, two, false, 3) == null);

        System.out.println(fail == 0 ? "AUTOFLOW_PASS " + pass : "AUTOFLOW_FAIL");
        if (fail != 0) System.exit(1);
    }
}

import hsh.ou.zz.BoardHit;

/**
 * 棋盘命中判定闸门。
 *
 * <p>这段数学最容易写错又最难在真机上发现：翻转棋盘只差一个 `8 - f` / `9 - r`，
 * 错了就是"点左边的子走了右边"。核心断言一条就够狠：
 * **翻转后的下标必须等于 89 - 未翻转下标**（棋盘 180° 对称）。
 */
public class BoardHitTest {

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
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        final float ox = 100f, oy = 50f, cw = 40f, ch = 44f;

        // 1) 九个点逐个对：交叉点中心命中自己
        for (int r = 0; r < 10; r++) {
            for (int f = 0; f < 9; f++) {
                float x = ox + f * cw, y = oy + r * ch;
                checkEq("center-r" + r + "f" + f, r * 9 + f, BoardHit.index(x, y, ox, oy, cw, ch, false));
            }
        }

        // 2) 翻转：下标必须是 89 - 未翻转（180° 对称）
        for (int idx = 0; idx < 90; idx++) {
            float x = BoardHit.xOf(idx, ox, cw, false);
            float y = BoardHit.yOf(idx, oy, ch, false);
            int flippedIdx = BoardHit.index(x, y, ox, oy, cw, ch, true);
            if (flippedIdx != 89 - idx) {
                check("flip-" + idx, false, "unflipped=" + idx + " flipped=" + flippedIdx);
                break;
            }
            if (idx == 89) check("flip-all", true, "");
        }

        // 3) 偏差在半格内仍命中最近点
        checkEq("half-cell-left", 0, BoardHit.index(ox + 0.49f * cw, oy, ox, oy, cw, ch, false));
        checkEq("half-cell-up", 0, BoardHit.index(ox, oy + 0.49f * ch, ox, oy, cw, ch, false));

        // 4) 超出半格就出界
        checkEq("beyond-left", -1, BoardHit.index(ox - 0.51f * cw, oy, ox, oy, cw, ch, false));
        checkEq("beyond-top", -1, BoardHit.index(ox, oy - 0.51f * ch, ox, oy, cw, ch, false));
        checkEq("beyond-right", -1, BoardHit.index(ox + 8.51f * cw, oy, ox, oy, cw, ch, false));
        checkEq("beyond-bottom", -1, BoardHit.index(ox, oy + 9.51f * ch, ox, oy, cw, ch, false));

        // 5) 未布局（cell 为 0）安全返回
        checkEq("unlaid-out", -1, BoardHit.index(0, 0, 0, 0, 0, 0, false));

        // 6) 画与命中用同一套换算：xOf/yOf 反算回来仍是同一点
        for (int idx : new int[]{0, 4, 8, 40, 81, 89}) {
            float x = BoardHit.xOf(idx, ox, cw, false);
            float y = BoardHit.yOf(idx, oy, ch, false);
            checkEq("roundtrip-" + idx, idx, BoardHit.index(x, y, ox, oy, cw, ch, false));
        }

        if (fails > 0) {
            System.out.println("BOARDHIT_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("BOARDHIT_PASS");
    }
}

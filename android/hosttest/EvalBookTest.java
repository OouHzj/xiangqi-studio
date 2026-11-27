import hsh.ou.zz.EvalBook;

/**
 * 评分仓库闸门。
 *
 * <p>真机上出现过一次"评分曲线有 +3.70 的孤峰，而当时局面只有 +0.04"。根因怀疑是
 * 两段式乱走棋的**短搜索**（0.8 秒）把主搜索（5 秒）的深结果覆盖掉了。
 * 这个测试把"浅的不许覆盖深的"钉死。
 */
public class EvalBookTest {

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
        EvalBook b = new EvalBook(64);

        // 1) 空仓库
        check("empty-has-false", !b.has(3));
        checkEq("empty-get-default", -999, b.get(3, -999));
        checkEq("empty-depth", -1, b.depthOf(3));
        checkEq("empty-size", 0, b.size());

        // 2) 正常写入
        check("offer-deep", b.offer(3, 8, 120));
        checkEq("deep-value", 120, b.get(3, 0));
        checkEq("deep-depth", 8, b.depthOf(3));
        checkEq("size-1", 1, b.size());

        // 3) 更深 → 覆盖
        check("offer-deeper", b.offer(3, 10, 90));
        checkEq("deeper-value", 90, b.get(3, 0));

        // 4) 更浅 → 拒绝（这就是"孤峰"的防线）
        check("offer-shallow-rejected", !b.offer(3, 4, 370));
        checkEq("shallow-kept-old", 90, b.get(3, 0));

        // 5) 层数太低的噪声一律不收
        check("too-shallow-rejected", !b.offer(4, EvalBook.MIN_DEPTH - 1, 500));
        check("too-shallow-not-stored", !b.has(4));

        // 6) 越界安全
        check("negative-ply-safe", !b.offer(-1, 9, 10));
        check("overflow-ply-safe", !b.offer(9999, 9, 10));

        // 7) 同层覆盖（同一深度重算，允许刷新）
        check("same-depth-overwrite", b.offer(3, 10, 70));
        checkEq("same-depth-value", 70, b.get(3, 0));

        // 8) reset
        b.reset();
        checkEq("after-reset-size", 0, b.size());
        check("after-reset-has-false", !b.has(3));

        if (fails > 0) {
            System.out.println("EVALBOOK_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("EVALBOOK_PASS");
    }
}

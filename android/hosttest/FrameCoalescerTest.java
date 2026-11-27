import hsh.ou.zz.FrameCoalescer;

/**
 * 帧合并闸门。
 *
 * <p>真机上踩过：120ms 节流"直接丢帧"，而这个引擎 0.1 秒就跑完深度 8，
 * 24 条 info 全在同一个窗口里 → 面板永远停在第一帧。这里把"合并、不丢"钉成断言。
 */
public class FrameCoalescerTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) {
        // 1) 200 条连发（同一毫秒）：只画第一帧，其余合并
        FrameCoalescer<String> c = new FrameCoalescer<>(120);
        int painted = 0;
        long now = 1000;
        for (int i = 0; i < 200; i++) {
            if (c.offer("f" + i, now)) painted++;
        }
        check("burst-paints-once", painted == 1, "painted=" + painted);
        check("burst-has-pending", c.hasPending());
        check("burst-needs-flush", c.needsFlush());
        // 合并的必须是**最后一帧**，不是中间某一帧
        String last = c.poll(now + 121);
        check("flush-returns-last", "f199".equals(last), "got=" + last);
        check("flush-clears-pending", !c.hasPending());

        // 2) 补画之后再过一整个窗口，可以立即再画
        //    （注意窗口是从"上次真正画"算起，补画也算一次画，所以要从补画时刻 +121 才算过窗）
        check("after-window-paints", c.offer("next", now + 121 + 130), "still throttled");

        // 3) 窗口内但只来一帧，也要能补画（这条防"整段搜索被吞"）
        FrameCoalescer<String> d = new FrameCoalescer<>(120);
        check("single-frame-paints", d.offer("a", 0));
        check("second-in-window-merged", !d.offer("b", 50));
        check("second-flush-returns", "b".equals(d.poll(120)));
        check("flush-delay-positive", d.flushDelayMs(0) >= 0);

        // 4) 连续窗口：每 120ms 一帧，应该每帧都画
        FrameCoalescer<String> e = new FrameCoalescer<>(120);
        int e_painted = 0;
        for (int i = 0; i < 10; i++) {
            if (e.offer("x" + i, i * 120L)) e_painted++;
        }
        check("steady-rate-all-paint", e_painted == 10, "painted=" + e_painted);

        // 5) window=0：永不合并
        FrameCoalescer<String> z = new FrameCoalescer<>(0);
        check("zero-window-paints", z.offer("a", 5) && z.offer("b", 5));

        if (fails > 0) {
            System.out.println("FRAMECOAL_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("FRAMECOAL_PASS");
    }
}

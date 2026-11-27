import hsh.ou.zz.ReportHistory;

/**
 * 复盘历史闸门。
 *
 * <p>两件事必须守住：① 历史文本坏了不能让报告打不开（decode 返回 null 跳过）；
 * ② "比上一盘"只比方向明确的指标，且没有上一盘时不要硬编一句对比。
 */
public class ReportHistoryTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        ReportHistory.Entry e1 = new ReportHistory.Entry(6, 0, 67, 320);
        checkEq("encode", "6|0|67|320", e1.encode());
        ReportHistory.Entry d = ReportHistory.Entry.decode("6|0|67|320");
        check("decode-ok", d != null && d.plies == 6 && d.agreePercent == 67, "d=" + (d == null ? "null" : d.encode()));

        // 坏数据：不崩、返回 null
        checkEq("decode-bad", null, ReportHistory.Entry.decode("乱七八糟"));
        checkEq("decode-short", null, ReportHistory.Entry.decode("1|2"));
        checkEq("decode-null", null, ReportHistory.Entry.decode(null));

        // 追加 + 截断
        String all = "";
        for (int i = 1; i <= 5; i++) {
            all = ReportHistory.push(all, new ReportHistory.Entry(i, 0, 50, 100), 3);
        }
        String[] lines = all.split("\n");
        checkEq("push-keeps-max", 3, lines.length);
        checkEq("push-latest-is-last", "5|0|50|100", lines[lines.length - 1]);
        checkEq("push-first-dropped", "3|0|50|100", lines[0]);

        // last：跳过坏行
        String dirty = "1|0|50|100\n坏行\n3|0|60|80";
        checkEq("last-skips-dirty", 3, ReportHistory.last(dirty).plies);
        checkEq("last-empty", null, ReportHistory.last(""));

        // compare：没有上一盘就没有这句话
        checkEq("compare-no-prev", "", ReportHistory.compare(null, e1));
        String cmp = ReportHistory.compare(d, e1);
        check("compare-has-numbers", cmp.contains("库命中 0→0") && cmp.contains("67%→67%"), cmp);
        check("compare-has-loss", cmp.contains("3.20") && cmp.contains("3.20"), cmp);
        // 对比对象是"历史里的上一份报告"，不是"刚才那盘"——文案必须说清楚
        check("compare-label", cmp.startsWith("比上次报告"), cmp);
        System.out.println("  [cmp] " + cmp);

        // 历史列表：坏行跳过、顺序保持、可读摘要
        String mix = "1|0|50|100\n坏行\n3|0|60|80";
        java.util.List<ReportHistory.Entry> ls = ReportHistory.list(mix);
        checkEq("list-count", 2, ls.size());
        checkEq("list-order-first", 1, ls.get(0).plies);
        checkEq("list-order-last", 3, ls.get(1).plies);
        checkEq("list-empty", 0, ReportHistory.list("").size());
        checkEq("line-text", "3 手 · 库 0 · 吻合 60% · 均损 0.80cp", ReportHistory.line(ls.get(1)));

        // 棋谱存档：含换行与竖线也要能原样往返
        String rec = "#fen|4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1\n1|0|h2e2|炮二平五||0|0\n";
        ReportHistory.Entry withRec = new ReportHistory.Entry(1, 0, 50, 10, rec);
        ReportHistory.Entry back = ReportHistory.Entry.decode(withRec.encode());
        check("record-roundtrip", back != null && rec.equals(back.record),
                back == null ? "null" : back.record.replace("\n", "\\n"));
        check("record-metrics-kept", back != null && back.plies == 1 && back.agreePercent == 50, "");
        // 老的四列记录：decodes 成功但 record 为空
        ReportHistory.Entry oldE = ReportHistory.Entry.decode("4|0|75|531");
        check("old-format-ok", oldE != null && oldE.record.isEmpty(), oldE == null ? "null" : oldE.record);

        // 导出命名与正文包装
        String nm = hsh.ou.zz.ReportExport.mdName(1_700_000_000_000L);
        // 历史列表：新的在前，且只给"均损最大"那条标「最差」
        java.util.List<hsh.ou.zz.ReportHistory.Entry> es = new java.util.ArrayList<>();
        es.add(new hsh.ou.zz.ReportHistory.Entry(10, 0, 100, 11));
        es.add(new hsh.ou.zz.ReportHistory.Entry(20, 0, 100, 66));
        es.add(new hsh.ou.zz.ReportHistory.Entry(30, 0, 100, 33));
        String[] sm = hsh.ou.zz.ReportHistory.summary(es, 10);
        check("summary-count", sm.length == 3, "len=" + sm.length);
        check("summary-newest-first", sm[0].startsWith("1. 30 手"), sm[0]);
        check("summary-worst-marked", sm[1].contains("最差"), sm[1]);
        check("summary-only-one-marked", sm[2].indexOf("最差") < 0 && sm[0].indexOf("最差") < 0, "");
        check("summary-single-no-mark",
                hsh.ou.zz.ReportHistory.summary(
                        java.util.Collections.singletonList(new hsh.ou.zz.ReportHistory.Entry(1, 0, 100, 99)), 10)[0]
                        .indexOf("最差") < 0, "");

        check("md-name-shape", nm.startsWith("复盘-") && nm.endsWith(".md"), nm);
        check("md-name-no-slash", !nm.contains("/"), nm);
        String md = hsh.ou.zz.ReportExport.markdown("总步数 8 手");
        check("md-has-title", md.startsWith("# 象棋分析"), md);
        check("md-has-body", md.contains("总步数 8 手"), md);

        // 导出 md：小节标题渲染成 ##，正文与报告头保持原样
        String md2 = hsh.ou.zz.ReportExport.markdown(
                "2026-11-04 04:30 · 共 3 手\n局面 rnbakabnr/9/1c5c1 w - - 0 1\n\n总步数 3 手\n\n开局偏离库内首选 1 手：\n  · 第 2 手 馬2进3\n\n走势：1-5 手 +0.22");
        check("md-h2-heading", md2.contains("## 开局偏离库内首选 1 手"), md2);
        check("md-keeps-body", md2.contains("总步数 3 手"), md2);
        check("md-no-h2-for-body", !md2.contains("## 总步数"), md2);
        check("md-keeps-title", md2.startsWith("# 象棋分析 · 复盘报告"), md2);

        // FEN 行包成行内代码；其它行不动
        String md3 = hsh.ou.zz.ReportExport.markdown(
                "2026-11-04 04:30 · 共 1 手\nFEN rnbakabnr/9/1c5c1 w - - 0 1\n\n总步数 1 手");
        check("md-fen-code", md3.contains("FEN `rnbakabnr/9/1c5c1 w - - 0 1`"), md3);
        check("md-fen-prefix-kept", md3.contains("FEN `"), md3);
        String md4 = hsh.ou.zz.ReportExport.markdown("2026-11-04 04:30 · 共 1 手\n局面 4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1");
        check("md-jumian-code", md4.contains("局面 `4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1`"), md4);

        // 数据缺口提示：覆盖够就不打扰，覆盖不足必须说清原因
        check("gap-none", hsh.ou.zz.ReportGaps.note(10, 8).isEmpty(), hsh.ou.zz.ReportGaps.note(10, 8));
        check("gap-zero", hsh.ou.zz.ReportGaps.note(8, 0).contains("8 手"), hsh.ou.zz.ReportGaps.note(8, 0));
        check("gap-hint", hsh.ou.zz.ReportGaps.note(8, 0).contains("连续分析"), hsh.ou.zz.ReportGaps.note(8, 0));
        check("gap-empty-game", hsh.ou.zz.ReportGaps.note(0, 0).isEmpty(), "");

        // 命中率统一写法
        checkEq("rate-zero", "0/8（0%）", hsh.ou.zz.ReportGaps.hitRate(0, 8));
        checkEq("rate-full", "8/8（100%）", hsh.ou.zz.ReportGaps.hitRate(8, 8));
        checkEq("rate-empty", "0/0", hsh.ou.zz.ReportGaps.hitRate(0, 0));

        // 新增"单步时长/轮到谁"两列：往返一致，且显示为 `单步 5s · 红走`
        hsh.ou.zz.ReportHistory.Entry e2 = new hsh.ou.zz.ReportHistory.Entry(8, 2, 75, 120, 5000, "w", "rec");
        hsh.ou.zz.ReportHistory.Entry back2 = hsh.ou.zz.ReportHistory.Entry.decode(e2.encode());
        check("entry2-roundtrip", back2 != null && back2.stepMs == 5000 && "w".equals(back2.side)
                && "rec".equals(back2.record), back2 == null ? "null" : back2.encode());
        check("entry2-line", hsh.ou.zz.ReportHistory.line(e2).contains("单步 5s · 红走"),
                hsh.ou.zz.ReportHistory.line(e2));
        // 老的四列记录仍能解析，且不显示新列
        hsh.ou.zz.ReportHistory.Entry old2 = hsh.ou.zz.ReportHistory.Entry.decode("4|0|75|531");
        check("old-still-ok", old2 != null && old2.stepMs == 0 && old2.side.isEmpty(),
                old2 == null ? "null" : old2.encode());

        // 快速档的解释口径
        check("gap-fast-tier", hsh.ou.zz.ReportGaps.note(8, 0, 0).contains("快速档"),
                hsh.ou.zz.ReportGaps.note(8, 0, 0));
        check("gap-standard-tier", hsh.ou.zz.ReportGaps.note(8, 0, 1).contains("数据不足"),
                hsh.ou.zz.ReportGaps.note(8, 0, 1));
        check("gap-fast-still-hides-when-covered", hsh.ou.zz.ReportGaps.note(10, 8, 0).isEmpty(),
                hsh.ou.zz.ReportGaps.note(10, 8, 0));

        if (fails > 0) {
            System.out.println("REPORTHIST_FAILED fails=" + fails);
            System.out.println("REPORTHIST_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("REPORTHIST_PASS");
    }
}

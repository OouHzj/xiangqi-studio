import hsh.ou.zz.ReportSections;

/**
 * 报告分节闸门。
 *
 * <p>报告越写越长，手机上首屏放不下。这里只测两件事：按空行切节切得准，
 * 以及"摘要只给前 N 节、全文给全部"——别把「展开全部」做成"永远展开"或"永远折叠"。
 */
public class ReportSectionsTest {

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
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        String text = "2026-11-04 01:20 · 共 8 手 · 内置引擎\n局面 4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1"
                + "\n\n总步数 8 手 · 开局库命中 2 手"
                + "\n\n战术落差最大：\n  · 第 2 手 炮二平五（搜索掉 10.70，静态 +0.08）"
                + "\n\n开局偏离库内首选 1 手：\n  · 第 3 手 馬2进3（库内首选 馬8进7，胜率差 1.5%）"
                + "\n\n红方最大失误：\n  没发现明显失误（或评分不足）"
                + "\n\n走势：1-5 手 +0.22";

        ReportSections rs = ReportSections.fromText(text);
        checkEq("sections-count", "6", String.valueOf(rs.size()));
        checkEq("first-title", "2026-11-04 01:20 · 共 8 手 · 内置引擎", rs.sections().get(0).title);
        check("first-body-has-fen", rs.sections().get(0).body.startsWith("局面 "),
                rs.sections().get(0).body);

        // 摘要：只给前 4 节
        String brief = rs.briefText("", 4);
        check("brief-has-4", brief.contains("开局偏离库内首选") && !brief.contains("走势："),
                brief);
        // 全文：给全部
        String full = rs.fullText("");
        check("full-has-all", full.contains("走势：") && full.contains("战术落差最大"), full);
        // 头部可单独拼
        String withHeader = rs.briefText("【报告】", 1);
        check("header-prefixed", withHeader.startsWith("【报告】"), withHeader);

        // 边界
        checkEq("null-safe", "0", String.valueOf(ReportSections.fromText(null).size()));
        checkEq("empty-safe", "0", String.valueOf(ReportSections.fromText("").size()));
        checkEq("brief-zero", "", ReportSections.fromText(text).briefText("", 0));
        checkEq("brief-beyond", ReportSections.fromText(text).fullText(""),
                ReportSections.fromText(text).briefText("", 999));

        // 单换行不能当分节（正文内部是多行）
        ReportSections one = ReportSections.fromText("标题\n行1\n行2");
        checkEq("single-section", "1", String.valueOf(one.size()));
        check("multi-line-body", one.sections().get(0).body.contains("行2"), one.sections().get(0).body);

        // 折叠提示：还剩几节要说清楚；都显示了就不提示
        check("gap-hint-small", hsh.ou.zz.ReportSections.gapHint(3, 4).isEmpty(), hsh.ou.zz.ReportSections.gapHint(3, 4));
        check("gap-hint-count", hsh.ou.zz.ReportSections.gapHint(7, 4).contains("3 节"), hsh.ou.zz.ReportSections.gapHint(7, 4));
        check("gap-hint-hint", hsh.ou.zz.ReportSections.gapHint(7, 4).contains("展开全部"), "");

        // 只看某一方：按标题里的字筛，没匹配返回空
        hsh.ou.zz.ReportSections both = hsh.ou.zz.ReportSections.fromText(
                "总步数 8 手\n\n红方最大失误：第 3 手\n\n黑方最大失误：第 5 手\n\n走势：1-5 手 +0.22");
        hsh.ou.zz.ReportSections red = both.only("红");
        checkEq("only-red-count", 1, red.size());
        check("only-red-title", red.size() == 1 && red.sections().get(0).title.contains("红"), "");
        checkEq("only-none", 0, both.only("黄").size());

        // 分节规则：必须用空行分隔，否则两节会悄悄合并（第 248-249 轮的坑）
        hsh.ou.zz.ReportSections two = hsh.ou.zz.ReportSections.fromText(
                "红方最大失误：\n第 1 步 掉 6.10\n\n黑方最大失误：\n没发现明显失误");
        checkEq("split-blank-line", 2, two.size());
        hsh.ou.zz.ReportSections merged = hsh.ou.zz.ReportSections.fromText(
                "红方最大失误：\n第 1 步 掉 6.10\n黑方最大失误：\n没发现明显失误");
        checkEq("split-single-newline-merges", 1, merged.size());

        // 导出 .md：已知小节标题渲染成 "## "，局面行用代码块包住
        String md = hsh.ou.zz.ReportExport.markdown("开局偏离库内首选 1 手\n局面 rnbakabnr/9\n走势：1-5 手 +0.12");
        check("md-heading", md.contains("#") && md.contains("开局偏离"), md);   // 已知小节标题会被渲染成标题行
        check("md-fen-wrap", md.contains("`rnbakabnr/9`"), md);

        if (fails > 0) {
            System.out.println("REPORTSEC_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("REPORTSEC_PASS");
    }
}

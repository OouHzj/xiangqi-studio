import hsh.ou.zz.FilesMeta;

/** 棋谱列表展示信息闸门：手数、时间说法、大小、空列表提示。 */
public class FilesMetaTest {

    static int fails = 0;

    static void checkEq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) {
        long now = 1_700_000_000_000L;

        // 1) 手数：头行不算、空行不算、坏行不算
        String rec = "#fen|rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1\n"
                + "1|0|h2e2|炮二平五||0|0\n\n1|1|h9g7|马8进7||0|0\n";
        checkEq("plies-2", 2, FilesMeta.pliesFromText(rec));
        checkEq("plies-empty", 0, FilesMeta.pliesFromText(""));
        checkEq("plies-null", 0, FilesMeta.pliesFromText(null));
        checkEq("plies-header-only", 0, FilesMeta.pliesFromText("#fen|abc"));

        // 2) 时间说法
        checkEq("when-just-now", "刚刚", FilesMeta.when(now - 5_000L, now));
        checkEq("when-minutes", "3 分钟前", FilesMeta.when(now - 180_000L, now));
        check("when-today", FilesMeta.when(now - 7_200_000L, now).startsWith("今天 "),
                FilesMeta.when(now - 7_200_000L, now));
        check("when-older", FilesMeta.when(now - 40L * 86_400_000L, now).matches("\\d{2}-\\d{2} \\d{2}:\\d{2}"),
                FilesMeta.when(now - 40L * 86_400_000L, now));
        checkEq("when-zero", "—", FilesMeta.when(0, now));
        checkEq("when-future", "—", FilesMeta.when(now + 10_000L, now));

        // 3) 大小
        checkEq("size-bytes", "151 B", FilesMeta.size(151));
        checkEq("size-kb", "1.5 KB", FilesMeta.size(1536));

        // 4) 一行合成
        checkEq("row", "12 手 · 刚刚", FilesMeta.row(12, now - 1000L, now));
        checkEq("row-negative", "0 手 · 刚刚", FilesMeta.row(-3, now - 1000L, now));

        // 5) 空列表提示要能指导操作
        check("empty-hint", FilesMeta.emptyHint().contains("保存棋谱"), FilesMeta.emptyHint());

        // 类型标签：棋谱给手数，报告没有手数概念
        checkEq("type-hsh", "棋谱", FilesMeta.typeLabel("棋谱3148.hsh"));
        checkEq("type-pgn", "棋谱", FilesMeta.typeLabel("A.pgn"));
        checkEq("type-md", "报告", FilesMeta.typeLabel("复盘-1104-0402.md"));
        checkEq("type-none", "", FilesMeta.typeLabel("readme.txt"));
        checkEq("row-hsh", "棋谱 · 12 手 · 刚刚", FilesMeta.rowFor("x.hsh", 12, now - 1000L, now));
        check("row-md", FilesMeta.rowFor("x.md", 7, now - 1000L, now).startsWith("报告 · 刚刚"),
                FilesMeta.rowFor("x.md", 7, now - 1000L, now));
        check("row-md-no-hands", !FilesMeta.rowFor("x.md", 7, now - 1000L, now).contains("手"),
                FilesMeta.rowFor("x.md", 7, now - 1000L, now));

        // 批量清理只认报告（.md），棋谱绝不能被带上
        check("is-report-md", FilesMeta.isReport("复盘-1104-0402.md"), "");
        check("is-report-upper", FilesMeta.isReport("A.MD"), "");
        check("is-report-hsh-no", !FilesMeta.isReport("棋谱3148.hsh"), "");
        check("is-report-pgn-no", !FilesMeta.isReport("A.pgn"), "");
        check("is-report-null", !FilesMeta.isReport(null), "");

        // 分组：棋谱 / 报告
        checkEq("group-hsh", "棋谱", FilesMeta.typeLabel("a.hsh"));
        checkEq("group-pgn", "棋谱", FilesMeta.typeLabel("b.pgn"));
        checkEq("group-md", "报告", FilesMeta.typeLabel("c.md"));
        checkEq("group-other", "", FilesMeta.typeLabel("d.txt"));

        if (fails > 0) {
            System.out.println("FILESMETA_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("FILESMETA_PASS");
    }
}

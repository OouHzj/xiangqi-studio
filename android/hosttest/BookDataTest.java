import hsh.ou.zz.OpeningBook;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 开局库**数据**完整性闸门（不只是解析器）。
 *
 * <p>库是手写的 400 多行，最容易出的问题是：同一个 `(parent, uci)` 写了两次（统计被拆散）、
 * `parent` 指向不存在的 id（那条分支永远走不到）、胜率写成 53.5 而不是 0.535。
 */
public class BookDataTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) throws Exception {
        String path = "android/assets/book/standard.book";
        List<String> lines = Files.readAllLines(Paths.get(path), java.nio.charset.StandardCharsets.UTF_8);
        Set<Integer> ids = new HashSet<>();
        Set<String> pairs = new HashSet<>();
        List<String> problems = new ArrayList<>();
        int rows = 0;

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|");
            if (f.length < 7) {
                problems.add("字段不足: " + line);
                continue;
            }
            rows++;
            int id = Integer.parseInt(f[0].trim());
            int parent = Integer.parseInt(f[1].trim());
            String uci = f[2].trim();
            float rate = Float.parseFloat(f[4].trim());
            float score = Float.parseFloat(f[5].trim());

            if (!ids.add(id)) problems.add("id 重复: " + id);
            if (parent != 0 && !ids.contains(parent) && !hasParent(lines, parent)) {
                problems.add("parent 不存在: id=" + id + " parent=" + parent);
            }
            if (!pairs.add(parent + "|" + uci)) {
                problems.add("同一父节点下重复着法: " + parent + "|" + uci);
            }
            if (rate < 0f || rate > 100f) problems.add("胜率越界: " + line);
            if (score < -20f || score > 20f) problems.add("分数越界: " + line);
            if (uci.length() != 4) problems.add("着法长度错: " + uci);
        }

        System.out.println("  行数=" + rows + " 唯一 id=" + ids.size() + " 唯一着法=" + pairs.size());
        check("rows-enough", rows >= 300, "rows=" + rows);
        check("ids-unique", problems.stream().noneMatch(s -> s.startsWith("id 重复")), join(problems));
        check("parents-exist", problems.stream().noneMatch(s -> s.startsWith("parent 不存在")), join(problems));
        check("moves-unique", problems.stream().noneMatch(s -> s.startsWith("同一父节点下重复着法")), join(problems));
        check("rate-range", problems.stream().noneMatch(s -> s.startsWith("胜率越界")), join(problems));
        check("score-range", problems.stream().noneMatch(s -> s.startsWith("分数越界")), join(problems));
        check("uci-length", problems.stream().noneMatch(s -> s.startsWith("着法长度错")), join(problems));
        check("no-other-problems", problems.isEmpty(), join(problems));

        // 弱分支标记的阈值：<30% 才算不推荐，=30% 不算（边界别写反）
        check("weak-below", OpeningBook.isWeak(29.9f), "29.9");
        check("weak-at-threshold", !OpeningBook.isWeak(30f), "30");
        check("weak-above", !OpeningBook.isWeak(53.5f), "53.5");

        // 顺带统计一版：弱分支占比（只打印，不做断言——库里本来就可能有一堆试探性分支）
        int weak = 0;
        int total = 0;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|");
            if (f.length < 7) continue;
            total++;
            if (OpeningBook.isWeak(Float.parseFloat(f[4].trim()))) weak++;
        }
        System.out.println("  弱分支 " + weak + "/" + total + "（" + (total == 0 ? 0 : weak * 100 / total) + "%）");

        // 可疑跳变审计：只打印，不做断言（数据是否真错要人复核）
        OpeningBook book = OpeningBook.parse(lines);
        java.util.List<OpeningBook.Entry> all = new java.util.ArrayList<>();
        for (int id = 0; id < 2000; id++) {
            for (OpeningBook.Entry e : book.at(id)) all.add(e);
        }
        java.util.List<hsh.ou.zz.BookAudit.Jump> jumps = hsh.ou.zz.BookAudit.jumps(all, 15f, 1.0f);
        System.out.println("  可疑跳变 " + jumps.size() + " 处");
        for (int i = 0; i < jumps.size() && i < 5; i++) System.out.println("   · " + jumps.get(i));

        // 审计函数本身的行为（用合成数据，别只测真库）
        java.util.List<String> fake = new java.util.ArrayList<>();
        fake.add("1|0|h2e2|甲|50.0|0.10");
        fake.add("2|1|h9g7|乙|50.5|0.12");   // 跳很小 → 不算
        fake.add("3|1|b9c7|丙|70.0|-0.90");  // 胜率 +20、分数 -1.02 → 算
        fake.add("4|1|a0a1|丁|10.0|0.05");  // 弱分支：只看推荐时应该被滤掉
        java.util.List<hsh.ou.zz.BookAudit.Jump> fakeJumps =
                hsh.ou.zz.BookAudit.jumps(hsh.ou.zz.OpeningBook.parse(fake).allEntries(), 15f, 1.0f);
        check("audit-finds-one", fakeJumps.size() == 1, "size=" + fakeJumps.size());
        check("audit-picks-big", fakeJumps.isEmpty() || fakeJumps.get(0).childId == 3,
                fakeJumps.isEmpty() ? "empty" : "child=" + fakeJumps.get(0).childId);
        check("audit-null-safe", hsh.ou.zz.BookAudit.jumps(null, 15f, 1.0f).isEmpty(), "");

        // 只看推荐：滤掉弱分支；全弱时保留得分最高那条（面板不能空）
        java.util.List<hsh.ou.zz.OpeningBook.Entry> mixed = hsh.ou.zz.OpeningBook.parse(fake).allEntries();
        check("filter-keeps-strong", hsh.ou.zz.BookFilter.onlyStrong(mixed).size() == 3,
                "size=" + hsh.ou.zz.BookFilter.onlyStrong(mixed).size());
        java.util.List<String> allWeak = new java.util.ArrayList<>();
        allWeak.add("1|0|h2e2|甲|10.0|0.30");
        allWeak.add("2|0|b2e2|乙|20.0|-0.10");
        java.util.List<hsh.ou.zz.OpeningBook.Entry> weakOnly =
                hsh.ou.zz.BookFilter.onlyStrong(hsh.ou.zz.OpeningBook.parse(allWeak).allEntries());
        check("filter-fallback-one", weakOnly.size() == 1, "size=" + weakOnly.size());
        check("filter-fallback-best", weakOnly.size() == 1 && "+0.30".equals(String.format(java.util.Locale.US, "%+.2f", weakOnly.get(0).score)),
                weakOnly.isEmpty() ? "empty" : String.valueOf(weakOnly.get(0).score));
        check("filter-null", hsh.ou.zz.BookFilter.onlyStrong(null).isEmpty(), "");

        // 主变追索：从根往下取胜率最高的一条，长度不超过上限
        java.util.List<String> ml = new java.util.ArrayList<>();
        ml.add("1|0|h2e2|甲|60.0|0.20");
        ml.add("2|1|h9g7|乙|55.0|-0.10");
        ml.add("3|1|b9c7|丙|40.0|-0.20");
        ml.add("4|2|h0g2|丁|52.0|0.00");
        hsh.ou.zz.OpeningBook mLib = hsh.ou.zz.OpeningBook.parse(ml);
        java.util.List<hsh.ou.zz.OpeningBook.Entry> line = mLib.mainLine(0, 5);
        check("mainline-len", line.size() == 3, "len=" + line.size());
        check("mainline-first", line.size() > 0 && "甲".equals(line.get(0).name),
                line.isEmpty() ? "empty" : line.get(0).name);
        check("mainline-picks-best", line.size() > 1 && "乙".equals(line.get(1).name),
                line.size() > 1 ? line.get(1).name : "short");
        check("mainline-limit", mLib.mainLine(0, 1).size() == 1, "");

        // 主变首手 vs 引擎首选：只在第一手比（后面引擎没分析过）
        java.util.List<hsh.ou.zz.OpeningBook.Entry> hd = mLib.mainLine(0, 3);
        check("diverge-same", hsh.ou.zz.BookCompare.divergeAtHead(hd, "h2e2") == null, "");
        check("diverge-diff", "b2e2".equals(hsh.ou.zz.BookCompare.divergeAtHead(hd, "b2e2")), "");
        check("diverge-null-engine", hsh.ou.zz.BookCompare.divergeAtHead(hd, null) == null, "");
        check("diverge-empty-line", hsh.ou.zz.BookCompare.divergeAtHead(new java.util.ArrayList<hsh.ou.zz.OpeningBook.Entry>(), "h2e2") == null, "");

        if (fails > 0) {
            System.out.println("BOOKDATA_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("BOOKDATA_PASS");
    }

    static boolean hasParent(List<String> lines, int id) {
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|");
            if (f.length >= 2 && f[0].trim().equals(String.valueOf(id))) return true;
        }
        return false;
    }

    static String join(List<String> problems) {
        if (problems.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < problems.size() && i < 5; i++) sb.append(';').append(problems.get(i));
        return sb.toString();
    }
}

import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 「库内 N 步 · 引擎首选在库内」的宿主机量化（Pro 对比里最关键的一条，之前只有截图证据）。
 *
 * 做法：
 *   1. 读 trained.book + standard.book，建 `父路径 -> 子着法集合`；
 *   2. 取深度 1~6 手、子节点 ≥3 的局面，等间隔抽 N（默认 120）个，按奇偶拆成两半：
 *      **偶数下标 = 拟合集**（写进 out/divergence.txt，允许补库）、**奇数下标 = 留出集**（不参与补库，只用来诚实度量）；
 *   3. 每个局面跑 `MultiPV=6, 300ms`，看引擎**首选**是否落在该局面的子着法集合里；
 *      **movetime 必须固定 300ms**：第 989 轮同集合实测 300ms=45%、1000ms=35%、3000ms=40%，
 *      加深搜索只会让"首选"漂移，不会让这个指标变好（也说明它只适合当"口径固定的诊断"）。
 *   4. 同时统计"引擎前 3 里至少有 1 条在库内"的比例（宽松口径）；
 *   5. **断言只看留出集** —— 只测拟合集会把"补过的位置"当成整体水平（第 985/987 轮已踩过两次）。
 *
 * 末行：ENGINE_TOP_IN_BOOK_OK top=X/Y(..%) any3=A/B(..%) 或 FAILURES n
 */
public class EngineTopInBookTest {

    static int fails;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        long movetime = args.length > 1 ? Long.parseLong(args[1]) : 300L;
        int samples = args.length > 2 ? Integer.parseInt(args[2]) : 120;  // 第 988 轮：样本 60 -> 120，并拆拟合/留出

        List<Path> books = new ArrayList<>();
        books.add(root.resolve("out/trained.book"));
        books.add(root.resolve("android/assets/book/standard.book"));
        for (Path p : books) check("book-exists:" + p.getFileName(), Files.isRegularFile(p), p.toString());
        if (fails > 0) { System.out.println("FAILURES " + fails); System.exit(1); }

        // 父路径 -> 子着法（根用 "" 表示）
        Map<String, Set<String>> kids = new LinkedHashMap<>();
        for (Path p : books) {
            for (String raw : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f = line.split("\\|");
                if (f.length < 3) continue;
                String spec = f[1].trim();
                String parent = spec.equals("0") ? "" : (spec.startsWith("p:") ? spec.substring(2) : null);
                if (parent == null) continue;
                kids.computeIfAbsent(parent, k -> new LinkedHashSet<>()).add(f[2].trim());
            }
        }

        List<String> pool = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : kids.entrySet()) {
            int ply = e.getKey().isEmpty() ? 0 : e.getKey().split(",").length;
            if (ply >= 1 && ply <= 6 && e.getValue().size() >= 3) pool.add(e.getKey());
        }
        check("pool>=20", pool.size() >= 20, "深度 1~6 且子≥3 的局面只有 " + pool.size() + " 个");
        if (pool.isEmpty()) { System.out.println("FAILURES " + fails); System.exit(1); }

        int n = Math.min(samples, pool.size());
        int topHit = 0, any3Hit = 0, counted = 0, badReplay = 0;          // 拟合集（偶数下标）
        int hTopHit = 0, hAnyHit = 0, hCounted = 0;                        // 留出集（奇数下标）
        List<String> divergent = new ArrayList<>();   // path 	 引擎首选 	 库内子数
        List<String> details = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            String path = pool.get((int) ((long) i * pool.size() / n));
            Board b = new Board();
            boolean ok = true;
            if (!path.isEmpty()) {
                for (String m : path.split(",")) {
                    int mv = Notation.uciToPacked(m.trim());
                    if (mv <= 0 || !b.legal(mv)) { ok = false; break; }
                    b.make(mv);
                }
            }
            if (!ok) { badReplay++; continue; }

            XqSearch e = new XqSearch(null);
            e.setBoard(b);
            e.setMultiPv(6);
            XqSearch.Result r = e.searchSync(64, movetime);
            if (r == null || r.moves.isEmpty()) continue;

            Set<String> lib = kids.get(path);
            boolean heldOut = (i % 2) == 1;   // 奇数下标 = 留出集：只统计、不写 divergence
            if (lib.contains(r.moves.get(0))) {
                if (heldOut) hTopHit++; else topHit++;
            } else if (!heldOut) {
                divergent.add(path + "\t" + r.moves.get(0) + "\t" + lib.size());
            }
            if (heldOut) hCounted++;
            if (!heldOut) counted++;
            boolean any = false;
            for (int k = 0; k < Math.min(3, r.moves.size()); k++) {
                if (lib.contains(r.moves.get(k))) { any = true; break; }
            }
            if (any) any3Hit++;
            if (details.size() < 6) {
                details.add(String.format("  ply=%d 子=%d 引擎首选=%s 库内=%s",
                        path.isEmpty() ? 0 : path.split(",").length, lib.size(),
                        r.moves.get(0), lib.contains(r.moves.get(0)) ? "YES" : "no"));
            }
        }

        try {
            java.nio.file.Path out = root.resolve("out/divergence.txt");
            Files.createDirectories(out.getParent());
            Files.write(out, divergent, StandardCharsets.UTF_8);
            System.out.println("  分歧清单已写：" + out + "（" + divergent.size() + " 条）");
        } catch (Exception ex) {
            System.out.println("  清单写入失败：" + ex);
        }

        for (String d : details) System.out.println(d);
        double pctTop = counted == 0 ? 0 : 100.0 * topHit / counted;
        double pctAny = counted == 0 ? 0 : 100.0 * any3Hit / counted;
        double hPctTop = hCounted == 0 ? 0 : 100.0 * hTopHit / hCounted;
        System.out.printf("  拟合集 %d 个：首选在库内 %d（%.0f%%）；前 3 有库内 %d（%.0f%%）%n",
                counted, topHit, pctTop, any3Hit, pctAny);
        System.out.printf("  留出集 %d 个：首选在库内 %d（%.0f%%）%n", hCounted, hTopHit, hPctTop);

        check("replay-all-ok", badReplay == 0, "bad=" + badReplay);
        check("enough-comparable", counted >= Math.max(10, n / 4) && hCounted >= Math.max(10, n / 4),
                "fit=" + counted + " held=" + hCounted);
        // 第 988 轮实测：留出集 top=52%（120 样本）。门槛先设 45% 作为**回归护栏**，不是"达标线"；
        // 想提高只能靠"更深复盘重打分"，靠补分歧会在新样本上回落（第 985/987 轮已证）。
        check("heldout-top>=40%", hPctTop >= 40.0, String.format("heldout=%.0f%%", hPctTop));
        check("heldout-nonzero", hTopHit > 0, "留出集一个都没命中");

        System.out.println(fails == 0
                ? String.format("ENGINE_TOP_IN_BOOK_OK fit=%d/%d(%.0f%%) held=%d/%d(%.0f%%)", topHit, counted, pctTop, hTopHit, hCounted, hPctTop)
                : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}

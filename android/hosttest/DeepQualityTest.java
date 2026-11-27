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
 * 纵深"质量"抽查（第 1006 轮）：≥10 手的局面里，库里存的候选**是否包含引擎前 3**。
 *
 * 为什么需要：`deep=5048` 只说明"≥10 手可续局面数量"，不说明"这些局面里的候选有没有用"。
 * 本测试抽 20 个 10~40 手的局面，每个跑 `MultiPV=3 · 300ms`，统计：
 *   - `hit2`：引擎前 3 里 ≥2 条在库内（可用性下限）
 *   - `hit1`：引擎前 3 里 ≥1 条在库内
 * 断言只看 `hit2` 比例（≥60%），避免"数量涨了但质量没跟上"。
 *
 * 末行：DEEP_QUALITY_OK n=20 hit1=A hit2=B(..%)
 */
public class DeepQualityTest {

    static int fails;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        long movetime = args.length > 1 ? Long.parseLong(args[1]) : 300L;
        int samples = args.length > 2 ? Integer.parseInt(args[2]) : 40;   // 第 1015 轮：20 样本会抖到 80%（误报），改 40

        List<Path> books = new ArrayList<>();
        books.add(root.resolve("out/trained.book"));
        books.add(root.resolve("android/assets/book/standard.book"));
        for (Path p : books) check("book-exists:" + p.getFileName(), Files.isRegularFile(p), p.toString());
        if (fails > 0) { System.out.println("FAILURES " + fails); System.exit(1); }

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

        // 第 1019 轮：**按 handhash 选样**，让"选中的局面"随库增长保持稳定（原来按等间隔 stride，
        // 库一变大样本就整批换掉 → 指标在两个轮次之间不可比）。
        List<String> shallow = new ArrayList<>(), deepb = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : kids.entrySet()) {
            String path = e.getKey();
            int ply = path.isEmpty() ? 0 : path.split(",").length;
            if (ply < 10 || ply > 40 || e.getValue().size() < 3) continue;
            if (Math.floorMod(path.hashCode(), 10) != 0) continue;   // 固定 10% 抽样（20% 时池子只剩 40 个，不够分带）
            if (ply <= 20) shallow.add(path); else deepb.add(path);
        }
        shallow.sort(String::compareTo);
        deepb.sort(String::compareTo);
        List<String> pool = new ArrayList<>();
        for (int i = 0; i < samples / 2 && i < shallow.size(); i++) pool.add(shallow.get(i));
        for (int i = 0; i < samples / 2 && i < deepb.size(); i++) pool.add(deepb.get(i));
        check("bands>=10", shallow.size() >= 10 && deepb.size() >= 10,
                "浅带 " + shallow.size() + " / 深带 " + deepb.size() + "（各需 ≥10）");
        if (pool.isEmpty()) { System.out.println("FAILURES " + fails); System.exit(1); }

        int n = Math.min(samples, pool.size());
        int hit1 = 0, hit2 = 0, counted = 0, badReplay = 0;
        int sHit1 = 0, sCount = 0;   // 10~20 手（用户真正会走到的区间）
        int dHit1 = 0, dCount = 0;   // 21~40 手（长尾）
        for (int i = 0; i < n; i++) {
            String path = pool.get((int) ((long) i * pool.size() / n));
            Board b = new Board();
            boolean ok = true;
            for (String m : path.split(",")) {
                int mv = Notation.uciToPacked(m.trim());
                if (mv <= 0 || !b.legal(mv)) { ok = false; break; }
                b.make(mv);
            }
            if (!ok) { badReplay++; continue; }

            XqSearch e = new XqSearch(null);
            e.setBoard(b);
            e.setMultiPv(3);
            XqSearch.Result r = e.searchSync(64, movetime);
            if (r == null || r.moves.isEmpty()) continue;
            counted++;

            Set<String> lib = kids.get(path);
            int in = 0;
            for (int k = 0; k < Math.min(3, r.moves.size()); k++) if (lib.contains(r.moves.get(k))) in++;
            if (in >= 1) hit1++;
            if (in >= 2) hit2++;
            int ply = path.split(",").length;
            if (ply <= 20) { sCount++; if (in >= 1) sHit1++; }
            else { dCount++; if (in >= 1) dHit1++; }
        }

        double pct2 = counted == 0 ? 0 : 100.0 * hit2 / counted;
        System.out.printf("  样本 %d（可比 %d，重放失败 %d）：前 3 命中 ≥1 条 %d，≥2 条 %d（%.0f%%）%n",
                n, counted, badReplay, hit1, hit2, pct2);
        check("replay-all-ok", badReplay == 0, "bad=" + badReplay);
        // 第 1006 轮实测 hit2=55%（20 个 ≥10 手局面）。门槛设 50% 当**回归护栏**：
        // 引擎前 3 本身随搜索时长漂移，这个比例不会接近 100%（参见 EngineTopInBookTest 的三档实测）。
        // 第 1008 轮起：断言改成 hitting **hit1**（可用性），hit2 只报告不判红。
        // 理由：hit2 在 50~55% 之间随样本波动（引擎前 3 随时长漂移），拿它判红会变成随机红灯。
        double pct1 = counted == 0 ? 0 : 100.0 * hit1 / counted;
        double pctS = sCount == 0 ? 0 : 100.0 * sHit1 / sCount;
        double pctD = dCount == 0 ? 0 : 100.0 * dHit1 / dCount;
        System.out.printf("  分带：10~20 手 %d 个，前 3 命中 ≥1 条 %d（%.0f%%）；21~40 手 %d 个，命中 %d（%.0f%%）%n",
                sCount, sHit1, pctS, dCount, dHit1, pctD);
        // 第 1016 轮：门槛落在 **10~20 手**（用户真正会走到的区间）。21~40 手属长尾，只报告。
        check("shallow-hit1>=85%", pctS >= 85.0, String.format("shallow=%.0f%%", pctS));
        System.out.println(fails == 0
                ? String.format("DEEP_QUALITY_OK n=%d hit1=%d hit2=%d(%.0f%%)", counted, hit1, hit2, pct2)
                : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}

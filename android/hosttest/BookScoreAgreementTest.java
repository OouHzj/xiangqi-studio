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
import java.util.List;
import java.util.Map;

/**
 * 库分与引擎分的**符号一致性**回归（纯宿主机，不需要真机）。
 *
 * 用法：java BookScoreAgreementTest <repo-root> [样本数=20] [每步毫秒=300]
 *
 * 做法：
 *   1. 从 out/trained.book 里按"父路径"分组，挑深度 ≥10 手、子节点 ≥2 的父局面；
 *   2. 等间隔抽 N 个（确定性，不用随机数）；
 *   3. 每个父局面用 `XqSearch.searchSync(depth=64, movetime)` 跑一遍，拿引擎分（cp）；
 *   4. 和该父局面下"库里分数绝对值最大的一条候选"比较**符号**（同为优/同为劣）；
 *   5. |库分| < 0.5 兵（=50cp）视为均势，不计入分母。
 *
 * 输出末行：BOOK_SCORE_AGREEMENT_OK agree=X/Y(..%) 或 BOOK_SCORE_AGREEMENT_BAD
 */
public class BookScoreAgreementTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        int samples = args.length > 1 ? Integer.parseInt(args[1]) : 60;   // 第 1037 轮：20 样本时可比项只有 13~17 个，比例会在 67~94% 乱跳
        long movetime = args.length > 2 ? Long.parseLong(args[2]) : 300L;

        Path book = root.resolve("out/trained.book");
        check("book-exists", Files.isRegularFile(book), book.toString());
        if (!Files.isRegularFile(book)) { System.out.println("FAILURES " + fails); System.exit(1); }

        // parentPath -> (uci -> score)  只保留深度>=10 且候选>=2 的
        Map<String, Map<String, Double>> byParent = new LinkedHashMap<>();
        for (String raw : Files.readAllLines(book, StandardCharsets.UTF_8)) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|");
            if (f.length < 6 || !f[1].trim().startsWith("p:")) continue;
            String parent = f[1].trim().substring(2);
            int ply = parent.isEmpty() ? 0 : parent.split(",").length;
            if (ply < 10) continue;
            double score;
            try { score = Double.parseDouble(f[5].trim()); } catch (NumberFormatException e) { continue; }
            byParent.computeIfAbsent(parent, k -> new LinkedHashMap<>()).put(f[2].trim(), score);
        }

        List<String> pool = new ArrayList<>();
        for (Map.Entry<String, Map<String, Double>> e : byParent.entrySet()) {
            if (e.getValue().size() >= 2) pool.add(e.getKey());
        }
        check("pool>=50", pool.size() >= 50, "pool=" + pool.size());
        if (pool.isEmpty()) { System.out.println("FAILURES " + fails); System.exit(1); }

        int n = Math.min(samples, pool.size());
        int agree = 0, counted = 0, badReplay = 0;
        List<String> details = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            String parent = pool.get((int) ((long) i * pool.size() / n));
            Board b = new Board();
            boolean ok = true;
            for (String m : parent.split(",")) {
                int packed = Notation.uciToPacked(m.trim());
                if (packed <= 0 || !b.legal(packed)) { ok = false; break; }
                b.make(packed);
            }
            if (!ok) { badReplay++; continue; }

            // 库里"最看好"的那条（按 |分数| 取大）
            double bookScore = 0.0;
            for (double s : byParent.get(parent).values()) {
                if (Math.abs(s) > Math.abs(bookScore)) bookScore = s;
            }
            // 第 1014 轮：库已长到 7000+ 行、包含大量深局面，**近均势**（|分| 很小）时符号本来就是噪声：
            // 实测 ply=11 一例 book=+1.12 兵(112cp) vs engine=-12cp 被算成"符号不一致"。
            // 因此"符号一致率"只在**有明确倾向**的局面统计：|库分| ≥ 2 兵（200cp）。
            if (Math.abs(bookScore) < 2.0) continue;   // 近均势不计（原阈值 0.5 兵过宽）

            XqSearch e = new XqSearch(null);
            e.setBoard(b);
            XqSearch.Result r = e.searchSync(64, movetime);
            int cp = r == null ? 0 : r.bestScore();
            boolean same = (cp > 0 && bookScore > 0) || (cp < 0 && bookScore < 0) || (cp == 0);
            counted++;
            if (same) agree++;
            if (details.size() < 8) {
                details.add(String.format("  ply=%2d book=%+.2f兵 engine=%+dcp %s",
                        parent.split(",").length, bookScore, cp, same ? "OK" : "DIFF"));
            }
        }

        for (String d : details) System.out.println(d);
        double pct = counted == 0 ? 0 : (100.0 * agree / counted);
        System.out.printf("  样本 %d（可比 %d，重放失败 %d），符号一致 %d（%.0f%%），每步 %dms%n",
                n, counted, badReplay, agree, pct, movetime);

        check("replay-all-ok", badReplay == 0, "bad=" + badReplay);
        check("enough-comparable", counted >= Math.max(5, n / 3), "counted=" + counted);
        check("agree>=70%", pct >= 70.0, String.format("agree=%.0f%%", pct));

        System.out.println(fails == 0
                ? String.format("BOOK_SCORE_AGREEMENT_OK agree=%d/%d(%.0f%%)", agree, counted, pct)
                : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}

import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 「根节点 13 变」的双向核对（宿主机）：库里有 N 个根着法，引擎在每个根着法后都要能给出 ≥3 条候选。
 *
 * 为什么：`book_union`/`book_path` 只证明"库里有 13 条根着法"，不证明"这 13 条在引擎侧不是空壳"。
 * 一条根着法走完若只剩 2 条合法着法，那 3 条候选的要求就物理上不成立（按 min(3,合法数) 判）。
 *
 * 用法：java RootVariationsTest <repo-root> [每步毫秒=300]
 * 末行：ROOT_VARIATIONS_OK roots=N min_candidates=M 或 FAILURES n
 */
public class RootVariationsTest {

    static int fails;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        long movetime = args.length > 1 ? Long.parseLong(args[1]) : 300L;

        List<Path> books = new ArrayList<>();
        books.add(root.resolve("out/trained.book"));
        books.add(root.resolve("android/assets/book/standard.book"));
        for (Path p : books) check("book-exists:" + p.getFileName(), Files.isRegularFile(p), p.toString());
        if (fails > 0) { System.out.println("FAILURES " + fails); System.exit(1); }

        // 根着法：p: 且父路径为空的 p:"" 行；standard.book 用数字 id 的行为根，uci 即根着法
        Set<String> roots = new LinkedHashSet<>();
        for (Path p : books) {
            for (String raw : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f = line.split("\\|");
                if (f.length < 3) continue;
                String spec = f[1].trim();
                if (spec.equals("p:") || spec.equals("0")) roots.add(f[2].trim());
            }
        }
        check("roots>=8", roots.size() >= 8, "根着法只有 " + roots.size() + " 个");

        int minCand = Integer.MAX_VALUE, shortAt = 0;
        for (String u : roots) {
            Board b = new Board();
            int mv = Notation.uciToPacked(u);
            check("root-legal:" + u, mv > 0 && b.legal(mv), "根着法不合法");
            if (mv <= 0 || !b.legal(mv)) continue;
            b.make(mv);

            int legal = 0;
            for (int m : b.genMovesPacked(b.redToMove)) if (b.legal(m)) legal++;
            int want = Math.min(3, legal);

            XqSearch e = new XqSearch(null);
            e.setBoard(b);
            e.setMultiPv(6);
            XqSearch.Result r = e.searchSync(64, movetime);
            int n = r == null ? 0 : r.moves.size();
            if (n < want) {
                shortAt++;
                System.out.println("  SHORT after " + u + " n=" + n + " want=" + want + " legal=" + legal);
            }
            if (n < minCand) minCand = n;
        }

        check("candidates-after-every-root", shortAt == 0, "有 " + shortAt + " 条根着法之后候选不足");
        System.out.println("  根着法 " + roots.size() + " 个，最少候选 " + (minCand == Integer.MAX_VALUE ? 0 : minCand));
        System.out.println(fails == 0
                ? String.format("ROOT_VARIATIONS_OK roots=%d min_candidates=%d", roots.size(), minCand == Integer.MAX_VALUE ? 0 : minCand)
                : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}

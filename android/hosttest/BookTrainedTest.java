import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 训练库（p: 路径格式）宿主机合法性回归 —— 不需要真机。
 *
 * 用法：java BookTrainedTest <repo-root>
 *
 * 校验每一行 id|parent|uci|name|rate|score：
 *   1. parent 若是 `p:a,b,c`，从开局起逐手重放，每一步必须合法；
 *   2. 本行 uci 在重放后的局面上必须合法；
 *   3. (parent, uci) 不得重复；
 *   4. 胜率在 5~95、|分数| ≤ 99.99 兵。
 */
public class BookTrainedTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void checkEq(String name, long want, long got) {
        check(name, want == got, "want=" + want + " got=" + got);
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        Path book = root.resolve("out/trained.book");
        check("trained-exists", Files.isRegularFile(book), book.toString());
        if (!Files.isRegularFile(book)) {
            System.out.println("FAILURES " + fails);
            System.exit(1);
        }

        List<String> lines = Files.readAllLines(book, StandardCharsets.UTF_8);
        int rows = 0, badChain = 0, badMove = 0, dup = 0, badRate = 0, badScore = 0;
        String firstBad = "";
        Set<String> keys = new HashSet<>();

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|");
            if (f.length < 6) continue;
            rows++;

            String parent = f[1].trim();
            String uci = f[2].trim();

            Board b = new Board();
            boolean chainOk = true;
            if (parent.startsWith("p:")) {
                String spec = parent.substring(2);
                if (!spec.isEmpty()) {
                    for (String m : spec.split(",")) {
                        String mv = m.trim();
                        if (mv.isEmpty()) continue;
                        int packed = Notation.uciToPacked(mv);
                        if (packed <= 0 || !b.legal(packed)) { chainOk = false; break; }
                        b.make(packed);
                    }
                }
            }
            if (!chainOk) {
                badChain++;
                if (firstBad.isEmpty()) firstBad = "chain " + parent;
                continue;
            }

            int packed = Notation.uciToPacked(uci);
            if (packed <= 0 || !b.legal(packed)) {
                badMove++;
                if (firstBad.isEmpty()) firstBad = "move " + parent + " -> " + uci;
            }

            String key = parent + "|" + uci;
            if (!keys.add(key)) dup++;

            try {
                double rate = Double.parseDouble(f[4].trim());
                if (rate < 5.0 || rate > 95.0) badRate++;
            } catch (NumberFormatException e) { badRate++; }
            try {
                double score = Double.parseDouble(f[5].trim());
                if (Math.abs(score) > 99.99) badScore++;
            } catch (NumberFormatException e) { badScore++; }
        }

        System.out.println("  rows=" + rows);
        checkEq("trained-broken-chains", 0, badChain);
        checkEq("trained-illegal-moves", 0, badMove);
        checkEq("trained-duplicate-keys", 0, dup);
        checkEq("trained-rate-range", 0, badRate);
        checkEq("trained-score-range", 0, badScore);
        check("trained-size>3000", rows > 3000, "rows=" + rows);
        if (!firstBad.isEmpty()) System.out.println("  first bad: " + firstBad);

        System.out.println(fails == 0 ? "BOOK_TRAINED_OK" : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}

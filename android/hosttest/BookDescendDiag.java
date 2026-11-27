import hsh.ou.zz.OpeningBook;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 诊断：训练库的 `p:` 路径行在 `withUserLines()`（= 真机 `loadMerged` 的路径）里能否串成完整链。
 *
 * 关键（第 1034 轮纠正）：`OpeningBook.parse()` 只认**数字 id** 的旧格式，
 * `p:` 行会被 NumberFormatException 直接丢掉；真正吃 `p:` 的是 `addUserLine()/withUserLines()`。
 * 而 `addUserLine()` 对 `p:` 的父节点解析是 **descend 当前已装载的节点**，所以**依赖行序**。
 *
 * 用法：java BookDescendDiag <repo-root> "<u1,u2,...>"
 * 末行：BOOK_DESCEND_DIAG asis=N sorted=M total=T
 */
public class BookDescendDiag {

    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        List<String> path = new ArrayList<>();
        for (String u : args[1].split(",")) path.add(u.trim());

        List<String> std = Files.readAllLines(root.resolve("android/assets/book/standard.book"), StandardCharsets.UTF_8);
        List<String> trained = new ArrayList<>();
        for (String line : Files.readAllLines(root.resolve("out/trained.book"), StandardCharsets.UTF_8)) {
            if (line == null) continue;
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            trained.add(t);
        }

        // 1) 真机路径：standard + trained 原始行序
        OpeningBook b1 = OpeningBook.parse(std);
        OpeningBook.withUserLines(b1, trained);
        List<String> m1 = new ArrayList<>();
        b1.descend(path, m1);

        // 2) 训练库按父路径深度升序（浅→深）
        List<String> sorted = new ArrayList<>(trained);
        sorted.sort(Comparator.comparingInt(BookDescendDiag::depthOf));
        OpeningBook b2 = OpeningBook.parse(std);
        OpeningBook.withUserLines(b2, sorted);
        List<String> m2 = new ArrayList<>();
        b2.descend(path, m2);

        System.out.println("AS-IS  matched=" + m1.size() + "/" + path.size() + "  (真机同序)");
        System.out.println("SORTED matched=" + m2.size() + "/" + path.size() + "  (浅→深重排)");
        for (int i = 0; i < path.size(); i++) {
            boolean ok = i < m1.size();
            System.out.println("  ply " + (i + 1) + " " + path.get(i) + " " + (ok ? "HIT" : "BREAK"));
            if (!ok) break;
        }
        System.out.println("BOOK_DESCEND_DIAG asis=" + m1.size() + " sorted=" + m2.size() + " total=" + path.size());
    }

    static int depthOf(String line) {
        String[] f = line.split("\\|");
        if (f.length < 2) return 0;
        String spec = f[1].trim();
        if (!spec.startsWith("p:")) return 0;
        String p = spec.substring(2);
        return p.isEmpty() ? 0 : p.split(",").length;
    }
}

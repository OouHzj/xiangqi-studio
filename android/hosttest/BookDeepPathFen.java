import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;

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
 * 从训练库里挑一条**深路径**（默认 20~60 手、子≥3），输出其 FEN 与库内候选。
 * 用途：给真机验证"库内深局面的候选能在设备上列出来"提供输入。
 *
 * 用法：java BookDeepPathFen <repo-root> [最小手数=20] [最大手数=60] [最小子数=3]
 * 输出：
 *   第一行 FEN
 *   第二行 path=..., kids=uci1,uci2,...
 *   末行 BOOK_DEEP_FEN_OK plies=N kids=K
 */
public class BookDeepPathFen {

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        int minPly = args.length > 1 ? Integer.parseInt(args[1]) : 20;
        int maxPly = args.length > 2 ? Integer.parseInt(args[2]) : 60;
        int minKids = args.length > 3 ? Integer.parseInt(args[3]) : 3;

        List<Path> books = new ArrayList<>();
        books.add(root.resolve("out/trained.book"));
        books.add(root.resolve("android/assets/book/standard.book"));

        Map<String, Set<String>> kids = new LinkedHashMap<>();
        for (Path p : books) {
            if (!Files.isRegularFile(p)) continue;
            for (String raw : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] f = line.split("\\|");
                if (f.length < 3) continue;
                String spec = f[1].trim();
                if (!spec.startsWith("p:")) continue;
                kids.computeIfAbsent(spec.substring(2), k -> new LinkedHashSet<>()).add(f[2].trim());
            }
        }

        String best = null;
        int bestPly = -1;
        for (Map.Entry<String, Set<String>> e : kids.entrySet()) {
            String path = e.getKey();
            int ply = path.isEmpty() ? 0 : path.split(",").length;
            if (ply < minPly || ply > maxPly) continue;
            if (e.getValue().size() < minKids) continue;
            if (ply > bestPly) { best = path; bestPly = ply; }
        }
        if (best == null) {
            System.out.println("BOOK_DEEP_FEN_NONE");
            System.exit(1);
        }

        Board b = new Board();
        for (String m : best.split(",")) {
            int mv = Notation.uciToPacked(m.trim());
            if (mv <= 0 || !b.legal(mv)) {
                System.out.println("BOOK_DEEP_FEN_BAD move=" + m);
                System.exit(1);
            }
            b.make(mv);
        }
        Set<String> lib = kids.get(best);
        System.out.println(b.fen());
        System.out.println("path=" + best + " kids=" + String.join(",", lib));
        System.out.printf("BOOK_DEEP_FEN_OK plies=%d kids=%d%n", bestPly, lib.size());
    }
}

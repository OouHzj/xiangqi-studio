import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

/**
 * 临时探针：给一个 FEN，跑一次搜索，打印最佳着法/分数/PV，并验证 PV 每步合法。
 *
 * <p>用法：`PositionProbe "&lt;fen&gt;" [depth]`。用来快速判断"这个局面值不值得做成战术题"，
 * 不必每次都写一遍测试。不进 `Run-Test` 列表（需要参数）。
 */
public class PositionProbe {

    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("用法: PositionProbe \"<fen>\" [depth=8]");
            return;
        }
        String fen = args[0];
        int depth = args.length > 1 ? Integer.parseInt(args[1]) : 8;

        Board b = new Board();
        if (!b.fromFen(fen)) {
            System.out.println("FEN 解析失败: " + fen);
            return;
        }
        System.out.println("局面合法，轮到 " + (b.redToMove ? "红" : "黑") + " 走");

        XqSearch s = new XqSearch(null);
        s.setFen(fen);
        s.setMultiPv(1);
        XqSearch.Result r = s.searchSync(depth, 30000L);
        System.out.println("depth=" + r.depth + " nodes=" + r.nodes + " ms=" + r.millis
                + " best=" + r.best() + " score=" + r.bestScore());

        StringBuilder pv = new StringBuilder();
        Board pb = new Board();
        pb.fromFen(fen);
        boolean legalAll = true;
        for (String u : s.principalVariation(0)) {
            int packed = Notation.uciToPacked(u);
            if (!pb.legal(packed)) { legalAll = false; break; }
            pv.append(u).append(' ');
            pb.make(packed);
        }
        System.out.println("pv=" + pv.toString().trim() + (legalAll ? "  (全部合法)" : "  (有不合法着法)"));
    }
}

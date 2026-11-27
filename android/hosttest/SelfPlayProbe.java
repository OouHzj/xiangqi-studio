import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

/**
 * 自我对弈探针：从初始局面自动走 N 手（每手 depth 5），在指定手数处打印 FEN。
 *
 * <p>用途：造出**真实中局**局面，交给 {@link PositionProbe} 评估——手写稀疏残局难不住引擎（见 docs/verified.md），
 * 只有实战中局才有参考价值。
 *
 * <p>用法：`SelfPlayProbe [plies=20] [depth=5]`
 */
public class SelfPlayProbe {

    public static void main(String[] args) {
        int plies = args.length > 0 ? Integer.parseInt(args[0]) : 20;
        int depth = args.length > 1 ? Integer.parseInt(args[1]) : 5;

        Board b = new Board();
        System.out.println("start " + b.fen());
        for (int i = 1; i <= plies; i++) {
            XqSearch s = new XqSearch(null);
            s.setFen(b.fen());
            s.setMultiPv(1);
            XqSearch.Result r = s.searchSync(depth, 5000L);
            int packed = Notation.uciToPacked(r.best());
            if (packed == 0 || !b.legal(packed)) {
                System.out.println("ply " + i + " 无法继续（best=" + r.best() + "）");
                return;
            }
            b.make(packed);
            if (i % 5 == 0) {
                System.out.println("ply " + i + " " + b.fen());
            }
        }
    }
}

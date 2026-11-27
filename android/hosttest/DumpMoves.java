import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 打印 Java 侧开局全部伪合法/合法走法，供与 tools/xq.py 独立实现逐条比对。 */
public class DumpMoves {
    public static void main(String[] a) {
        Board b = new Board();
        List<String> pseudo = new ArrayList<>();
        List<String> legal = new ArrayList<>();
        for (int m : b.genMoves(true)) {
            String u = Notation.packedToUci(m);
            pseudo.add(u);
            if (b.legal(m)) legal.add(u);
        }
        Collections.sort(pseudo);
        Collections.sort(legal);
        System.out.println("PSEUDO " + pseudo.size());
        System.out.println("LEGAL " + legal.size());
        for (String s : legal) System.out.println(s);
    }
}

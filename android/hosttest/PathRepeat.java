import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 检查一条路径里是否出现重复局面（导航树会合并重复节点，导致"路径"变短 → 库查不到）。 */
public class PathRepeat {
    public static void main(String[] args) {
        Board b = new Board();
        Map<String, Integer> seen = new HashMap<>();
        seen.put(b.fen(), 0);
        String[] ms = args[0].split(",");
        int firstRepeat = -1;
        for (int i = 0; i < ms.length; i++) {
            int mv = Notation.uciToPacked(ms[i].trim());
            if (mv <= 0 || !b.legal(mv)) {
                System.out.println("ILLEGAL at ply " + (i + 1) + " " + ms[i]);
                return;
            }
            b.make(mv);
            String key = b.fen();
            if (seen.containsKey(key) && firstRepeat < 0) firstRepeat = i + 1;
            seen.put(key, i + 1);
        }
        System.out.println("PATH_REPEAT first_repeat_ply=" + firstRepeat + " total=" + ms.length);
    }
}

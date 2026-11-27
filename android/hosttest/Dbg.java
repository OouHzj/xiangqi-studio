import hsh.ou.zz.Board;
import java.util.List;
public class Dbg {
    public static void main(String[] x) {
        Board b = new Board();
        List<Integer> ms = b.genMoves(true);
        for (int m : ms) if (m / 90 == 74) System.out.println("from74 -> " + (m % 90) + " packed=" + m);
        System.out.println("legal 74->58 ? " + b.legal(74 * 90 + 58));
        System.out.println("legal 74->54 ? " + b.legal(74 * 90 + 54));
        System.out.println("sq74=" + b.sq[74] + " sq66=" + b.sq[66] + " sq65=" + b.sq[65] + " sq58=" + b.sq[58]);
    }
}

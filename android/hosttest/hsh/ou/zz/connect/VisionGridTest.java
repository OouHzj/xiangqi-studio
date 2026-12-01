package hsh.ou.zz.connect;

import hsh.ou.zz.Board;
import java.util.Arrays;

public final class VisionGridTest {
    private static final String LABELS = "nbakrcpRNAKBCP0";
    private static final String KINDS = "rnbakcp";

    public static void main(String[] args) {
        Board opening = new Board();
        float[][] standard = observation(opening.sq, false);
        VisionGrid.Position straight = VisionGrid.decode(standard, 1, 0, 0, 900, 1000);
        check(straight != null && straight.reliable && !straight.flipped
                && Arrays.equals(straight.squares, opening.sq), "opening");

        VisionGrid.Position reverse = VisionGrid.decode(observation(opening.sq, true), 1, 0, 0, 900, 1000);
        check(reverse != null && reverse.reliable && reverse.flipped
                && Arrays.equals(reverse.squares, opening.sq), "reversed opening");
        float[] cell = new float[2];
        reverse.lattice.oriented(true).point(9, 8, cell);
        check(Math.abs(cell[0] - 50) < 1 && Math.abs(cell[1] - 60) < 1, "reverse exact tap coordinate");

        standard[4 + LABELS.indexOf('n')][1] = .94f;
        VisionGrid.Position ambiguous = VisionGrid.decode(standard, 1, 0, 0, 900, 1000);
        check(ambiguous == null || !ambiguous.reliable, "ambiguous overlapping letters");

        float[][] blank = new float[19][1];
        check(VisionGrid.decode(blank, 1, 0, 0, 900, 1000) == null, "no false board");
        System.out.println("VISION_GRID_OK");
    }

    private static float[][] observation(int[] squares, boolean flip) {
        float[][] sample = new float[19][33];
        sample[0][0] = 410;
        sample[1][0] = 465;
        sample[2][0] = 720;
        sample[3][0] = 810;
        sample[18][0] = .98f;
        int i = 1;
        for (int index = 0; index < squares.length; index++) {
            int piece = squares[index];
            if (piece == 0) continue;
            char kind = KINDS.charAt(Math.abs(piece) - 1);
            if (piece > 0) kind = Character.toUpperCase(kind);
            int spot = flip ? 89 - index : index;
            sample[0][i] = 50 + Board.file(spot) * 90;
            sample[1][i] = 60 + Board.rank(spot) * 90;
            sample[2][i] = 83;
            sample[3][i] = 84;
            sample[4 + LABELS.indexOf(kind)][i] = .97f;
            i++;
        }
        return sample;
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        System.out.println("PASS " + name);
    }
}

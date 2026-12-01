package hsh.ou.zz.connect;

import hsh.ou.zz.Board;

/** Decodes the desktop YOLO board model and fits its piece centers to the 9×10 grid. */
final class VisionGrid {
    private static final String LABELS = "nbakrcpRNAKBCP0";
    private static final String PIECES = "rnbakcp";

    static final class Position {
        final Lattice lattice;
        final int[] squares;
        final int count;
        final boolean flipped;
        final boolean reliable;

        Position(Lattice lattice, int[] squares, int count, boolean flipped, boolean reliable) {
            this.lattice = lattice;
            this.squares = squares;
            this.count = count;
            this.flipped = flipped;
            this.reliable = reliable;
        }
    }

    private VisionGrid() {}

    static Position decode(float[][] boxes, float scale, int insetX, int insetY, int width, int height) {
        if (boxes.length != LABELS.length() + 4 || scale <= 0) return null;
        int boardColumn = LABELS.length() + 3;
        int best = -1;
        float bestScore = .64f;
        for (int i = 0; i < boxes[0].length; i++) {
            float score = boxes[boardColumn][i];
            if (score > bestScore) {
                best = i;
                bestScore = score;
            }
        }
        if (best < 0) return null;
        float x = (boxes[0][best] - insetX) / scale;
        float y = (boxes[1][best] - insetY) / scale;
        float boardWidth = boxes[2][best] / scale;
        float boardHeight = boxes[3][best] / scale;
        float left = x - boardWidth / 2f, top = y - boardHeight / 2f;
        float stepX = boardWidth / 8f, stepY = boardHeight / 9f;
        if (!Float.isFinite(left + top + stepX + stepY) || stepX < 12f || stepY < 12f
                || stepX / stepY < .66f || stepX / stepY > 1.50f
                || left < -stepX / 4 || top < -stepY / 4
                || left + boardWidth > width + stepX / 4
                || top + boardHeight > height + stepY / 4) return null;

        Hit[] cells = new Hit[90];
        for (int i = 0; i < boxes[0].length; i++) {
            if (boxes[boardColumn][i] >= .48f) continue;
            float fx = ((boxes[0][i] - insetX) / scale - left) / stepX;
            float fy = ((boxes[1][i] - insetY) / scale - top) / stepY;
            int file = Math.round(fx), rank = Math.round(fy);
            if (file < 0 || file > 8 || rank < 0 || rank > 9
                    || Math.abs(file - fx) > .42f || Math.abs(rank - fy) > .42f) continue;
            float pieceWidth = boxes[2][i] / scale / stepX;
            float pieceHeight = boxes[3][i] / scale / stepY;
            if (pieceWidth < .42f || pieceWidth > 1.42f || pieceHeight < .42f || pieceHeight > 1.42f) continue;

            int category = -1;
            float score = .32f, runnerUp = 0f;
            for (int c = 0; c < LABELS.length() - 1; c++) {
                float value = boxes[c + 4][i];
                if (value > score) {
                    runnerUp = score;
                    score = value;
                    category = c;
                } else if (value > runnerUp) {
                    runnerUp = value;
                }
            }
            if (category < 0) continue;
            int slot = rank * 9 + file;
            if (cells[slot] == null || score > cells[slot].score) {
                char label = LABELS.charAt(category);
                int piece = PIECES.indexOf(Character.toLowerCase(label)) + 1;
                cells[slot] = new Hit(Character.isUpperCase(label) ? piece : -piece,
                        score, score - runnerUp, fx, fy);
            }
        }

        Fit xf = new Fit(), yf = new Fit();
        int[] square = new int[90];
        int found = 0, unsure = 0;
        for (int i = 0; i < cells.length; i++) {
            Hit hit = cells[i];
            if (hit == null) continue;
            if (hit.score < .47f || hit.margin < .075f) {
                unsure++;
                continue;
            }
            square[i] = hit.piece;
            found++;
            xf.add(Board.file(i), hit.x);
            yf.add(Board.rank(i), hit.y);
        }
        int orientation = AutoFlow.orientation(square);
        if (orientation == 0) return null;
        boolean flipped = orientation < 0;
        if (flipped) {
            for (int i = 0; i < 45; i++) {
                int piece = square[i];
                square[i] = square[89 - i];
                square[89 - i] = piece;
            }
        }

        Lattice lattice = new Lattice();
        float[] xs = xf.bounds(left, stepX, 8);
        float[] ys = yf.bounds(top, stepY, 9);
        lattice.cx[0] = lattice.cx[3] = xs[0];
        lattice.cx[1] = lattice.cx[2] = xs[1];
        lattice.cy[0] = lattice.cy[1] = ys[0];
        lattice.cy[2] = lattice.cy[3] = ys[1];
        return new Position(lattice, square, found, flipped, unsure == 0 && sanePosition(square, found));
    }

    private static boolean sanePosition(int[] squares, int found) {
        if (found < 2 || found > 32) return false;
        int[] pieceCounts = new int[15];
        for (int i = 0; i < squares.length; i++) {
            int p = squares[i];
            pieceCounts[p + 7]++;
            if (Math.abs(p) != Board.K) continue;
            int file = Board.file(i), rank = Board.rank(i);
            if (file < 3 || file > 5 || (p > 0 ? rank < 7 : rank > 2)) return false;
        }
        if (pieceCounts[7 + Board.K] != 1 || pieceCounts[7 - Board.K] != 1) return false;
        for (int i = 1; i <= Board.P; i++) {
            int limit = i == Board.P ? 5 : 2;
            if (pieceCounts[i + 7] > limit || pieceCounts[7 - i] > limit) return false;
        }
        return true;
    }

    private static final class Hit {
        final int piece;
        final float score, margin, x, y;

        Hit(int piece, float score, float margin, float x, float y) {
            this.piece = piece;
            this.score = score;
            this.margin = margin;
            this.x = x;
            this.y = y;
        }
    }

    private static final class Fit {
        float indexSum, posSum, squared, products;
        int count, min = Integer.MAX_VALUE, max;

        void add(int index, float position) {
            count++;
            min = Math.min(min, index);
            max = Math.max(max, index);
            indexSum += index;
            posSum += position;
            squared += index * index;
            products += index * position;
        }

        float[] bounds(float start, float step, int span) {
            if (count >= 5 && max - min >= 4) {
                float variance = count * squared - indexSum * indexSum;
                float ratio = (count * products - indexSum * posSum) / variance;
                float shift = (posSum - ratio * indexSum) / count;
                float endShift = shift + (ratio - 1f) * span;
                if (Math.abs(shift) < .27f && Math.abs(endShift) < .27f) {
                    return new float[]{start + shift * step, start + (span + endShift) * step};
                }
            }
            return new float[]{start, start + step * span};
        }
    }
}

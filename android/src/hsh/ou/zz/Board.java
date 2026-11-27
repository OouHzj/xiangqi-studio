package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/** 象棋规则：棋盘 9 列 10 行，idx = rank*9+file，rank0=黑方底线，rank9=红方底线。
 *  红子 1..7 = 俥傌相仕帥炮兵，黑子为负值。 */
public class Board {
    public static final int R = 1, N = 2, B = 3, A = 4, K = 5, C = 6, P = 7;
    public int[] sq = new int[90];
    public boolean redToMove = true;

    public Board() { reset(); }

    public final void reset() {
        java.util.Arrays.fill(sq, 0);
        int[] back = {R, N, B, A, K, A, B, N, R};
        for (int f = 0; f < 9; f++) {
            sq[f] = -back[f];
            sq[81 + f] = back[f];
        }
        sq[19] = -C; sq[25] = -C;
        sq[64] = C; sq[70] = C;
        for (int f = 0; f < 9; f += 2) {
            sq[27 + f] = -P;
            sq[54 + f] = P;
        }
        redToMove = true;
    }

    public static int file(int i) { return i % 9; }
    public static int rank(int i) { return i / 9; }
    public static boolean isRed(int p) { return p > 0; }

    /** 着法缓冲上限：象棋单方伪合法着法的实测上限远小于此。 */
    public static final int MAX_MOVES = 256;
    // A rook has the largest range of any single piece: eight files and nine ranks.
    private static final int PIECE_MOVES = 17;
    private static final int[][] HORSE = {{-2, -1, -1, 0}, {-2, 1, -1, 0}, {2, -1, 1, 0}, {2, 1, 1, 0},
            {-1, -2, 0, -1}, {1, -2, 0, -1}, {-1, 2, 0, 1}, {1, 2, 0, 1}};
    private static final int[][] ELEPHANT = {{-2, -2}, {-2, 2}, {2, -2}, {2, 2}};
    private static final int[][] DIAGONAL = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
    private static final int[][] ORTHOGONAL = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    public List<Integer> genMoves(boolean red) {
        int[] buf = new int[MAX_MOVES];
        int n = genMovesInto(red, buf);
        List<Integer> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(buf[i]);
        return out;
    }

    /**
     * 无装箱版本：把 from*90+to 写进 out，返回条数。
     * 搜索里每个节点都要生成一次着法，用 int[] 能省掉每节点几十次 Integer 分配。
     */
    public int genMovesInto(boolean red, int[] out) {
        return genMovesInto(red, out, 0, out.length);
    }

    /**
     * 带偏移的版本：搜索里按层共用一个大数组，n[0] 是写指针、n[1] 是上限，
     * 这样每个节点都不用再分配对象。
     */
    public int genMovesInto(boolean red, int[] out, int off, int limit) {
        int[] n = {off, Math.min(limit, out.length)};
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0 || isRed(p) != red) continue;
            genFrom(i, p, out, n);
        }
        return n[0] - off;
    }

    /** 返回 from*90+to 列表（仅 pseudo-legal） */
    public List<Integer> genMovesPacked(boolean red) {
        List<Integer> raw = genMoves(red);
        return raw;
    }

    private void add(int[] out, int[] n, int from, int to) {
        int victim = sq[to];
        if (victim != 0 && isRed(victim) == isRed(sq[from])) return;
        if (n[0] >= n[1]) return;
        out[n[0]++] = from * 90 + to;
    }

    private void genFrom(int i, int p, int[] out, int[] n) {
        int f = file(i), r = rank(i);
        int ap = Math.abs(p);
        switch (ap) {
            case R:
                for (int d = 1; r - d >= 0; d++) { if (step(i, i - 9 * d, out, n)) break; }
                for (int d = 1; r + d <= 9; d++) { if (step(i, i + 9 * d, out, n)) break; }
                for (int d = 1; f - d >= 0; d++) { if (step(i, i - d, out, n)) break; }
                for (int d = 1; f + d <= 8; d++) { if (step(i, i + d, out, n)) break; }
                break;
            case N: {
                for (int[] m : HORSE) {
                    int nf = f + m[0], nr = r + m[1];
                    int lf = f + m[2], lr = r + m[3];
                    if (nf < 0 || nf > 8 || nr < 0 || nr > 9) continue;
                    if (sq[lr * 9 + lf] != 0) continue;
                    add(out, n, i, nr * 9 + nf);
                }
                break;
            }
            case B: {
                for (int[] m : ELEPHANT) {
                    int nf = f + m[0], nr = r + m[1];
                    int ef = f + m[0] / 2, er = r + m[1] / 2;
                    if (nf < 0 || nf > 8 || nr < 0 || nr > 9) continue;
                    if (isRed(p) && nr < 5) continue;
                    if (!isRed(p) && nr > 4) continue;
                    if (sq[er * 9 + ef] != 0) continue;
                    add(out, n, i, nr * 9 + nf);
                }
                break;
            }
            case A: {
                for (int[] m : DIAGONAL) {
                    int nf = f + m[0], nr = r + m[1];
                    if (nf < 3 || nf > 5) continue;
                    if (isRed(p)) { if (nr < 7 || nr > 9) continue; }
                    else { if (nr < 0 || nr > 2) continue; }
                    add(out, n, i, nr * 9 + nf);
                }
                break;
            }
            case K: {
                for (int[] m : ORTHOGONAL) {
                    int nf = f + m[0], nr = r + m[1];
                    if (nf < 3 || nf > 5) continue;
                    if (isRed(p)) { if (nr < 7 || nr > 9) continue; }
                    else { if (nr < 0 || nr > 2) continue; }
                    add(out, n, i, nr * 9 + nf);
                }
                break;
            }
            case C:
                for (int[] dir : ORTHOGONAL) {
                    int dr = dir[0], df = dir[1];
                    boolean jumped = false;
                    int cr = r, cf = f;
                    while (true) {
                        cr += dr; cf += df;
                        if (cr < 0 || cr > 9 || cf < 0 || cf > 8) break;
                        int cur = cr * 9 + cf;
                        if (!jumped) {
                            if (sq[cur] == 0) add(out, n, i, cur);
                            else jumped = true;
                        } else {
                            if (sq[cur] != 0) { add(out, n, i, cur); break; }
                        }
                    }
                }
                break;
            case P: {
                if (isRed(p)) {
                    if (r - 1 >= 0) add(out, n, i, i - 9);
                    if (r <= 4) { if (f - 1 >= 0) add(out, n, i, i - 1); if (f + 1 <= 8) add(out, n, i, i + 1); }
                } else {
                    if (r + 1 <= 9) add(out, n, i, i + 9);
                    if (r >= 5) { if (f - 1 >= 0) add(out, n, i, i - 1); if (f + 1 <= 8) add(out, n, i, i + 1); }
                }
                break;
            }
        }
    }

    private boolean step(int from, int to, int[] out, int[] n) {
        int victim = sq[to];
        if (victim == 0) { add(out, n, from, to); return false; }
        if (isRed(victim) != isRed(sq[from])) add(out, n, from, to);
        return true;
    }

    public boolean kingsFacing() {
        int rk = -1, bk = -1;
        for (int i = 0; i < 90; i++) {
            if (sq[i] == K) rk = i;
            if (sq[i] == -K) bk = i;
        }
        if (rk < 0 || bk < 0) return true;
        if (file(rk) != file(bk)) return false;
        for (int i = bk + 9; i < rk; i += 9) if (sq[i] != 0) return false;
        return true;
    }

    public boolean attacked(int target, boolean byRed) {
        int[] buf = new int[PIECE_MOVES];
        int[] n = {0, PIECE_MOVES};
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0 || isRed(p) != byRed) continue;
            n[0] = 0;
            genFrom(i, p, buf, n);
            for (int k = 0; k < n[0]; k++) {
                if (buf[k] % 90 == target) return true;
            }
        }
        return false;
    }

    public int kingSq(boolean red) {
        int k = red ? K : -K;
        for (int i = 0; i < 90; i++) if (sq[i] == k) return i;
        return -1;
    }

    public boolean legal(int packed) {
        if (packed < 0 || packed >= 90 * 90) return false;
        int from = packed / 90, to = packed % 90;
        int p = sq[from];
        if (p == 0 || isRed(p) != redToMove) return false;
        int[] buf = new int[PIECE_MOVES];
        int[] n = {0, PIECE_MOVES};
        genFrom(from, p, buf, n);
        for (int i = 0; i < n[0]; i++) if (buf[i] == packed) return safeAfter(from, to);
        return false;
    }

    /** All legal moves, ordered by captures first, then by origin and destination. */
    public List<Integer> legalMoves() {
        List<Integer> moves = new ArrayList<>();
        collectLegalMoves(moves);
        moves.sort((a, b) -> {
            boolean ac = sq[a % 90] != 0, bc = sq[b % 90] != 0;
            return ac == bc ? Integer.compare(a, b) : Boolean.compare(bc, ac);
        });
        return moves;
    }

    boolean hasLegalMove() { return collectLegalMoves(null); }

    // With no output list, the terminal-position check stops on its first legal move.
    private boolean collectLegalMoves(List<Integer> moves) {
        int[] buf = new int[PIECE_MOVES];
        int[] n = {0, PIECE_MOVES};
        for (int from = 0; from < sq.length; from++) {
            int p = sq[from];
            if (p == 0 || isRed(p) != redToMove) continue;
            n[0] = 0;
            genFrom(from, p, buf, n);
            for (int i = 0; i < n[0]; i++) {
                if (!safeAfter(from, buf[i] % 90)) continue;
                if (moves == null) return true;
                moves.add(buf[i]);
            }
        }
        return moves != null && !moves.isEmpty();
    }

    private boolean safeAfter(int from, int to) {
        int p = sq[from];
        int victim = sq[to];
        sq[to] = p; sq[from] = 0;
        boolean bad = kingsFacing() || attacked(kingSq(isRed(p)), !isRed(p));
        sq[from] = p; sq[to] = victim;
        return !bad;
    }

    public void make(int packed) {
        int from = packed / 90, to = packed % 90;
        sq[to] = sq[from]; sq[from] = 0;
        redToMove = !redToMove;
    }

    public void unmake(int packed, int captured) {
        int from = packed / 90, to = packed % 90;
        sq[from] = sq[to]; sq[to] = captured;
        redToMove = !redToMove;
    }

    public String fen() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 10; r++) {
            int empty = 0;
            for (int f = 0; f < 9; f++) {
                int p = sq[r * 9 + f];
                if (p == 0) { empty++; continue; }
                if (empty > 0) { sb.append(empty); empty = 0; }
                sb.append(ch(p));
            }
            if (empty > 0) sb.append(empty);
            if (r < 9) sb.append('/');
        }
        sb.append(redToMove ? " w - - 0 1" : " b - - 0 1");
        return sb.toString();
    }

    private char ch(int p) {
        char c;
        switch (Math.abs(p)) {
            case R: c = 'r'; break;
            case N: c = 'n'; break;
            case B: c = 'b'; break;
            case A: c = 'a'; break;
            case K: c = 'k'; break;
            case C: c = 'c'; break;
            default: c = 'p'; break;
        }
        return p > 0 ? Character.toUpperCase(c) : c;
    }

    /** 解析标准象棋 FEN（如 rnbakabnr/9/1c5c1/... w - - 0 1）。失败返回 false 且不动棋盘。 */
    public boolean fromFen(String fen) {
        if (fen == null) return false;
        String[] parts = fen.trim().split("\\s+");
        if (parts.length < 1) return false;
        String[] rows = parts[0].split("/");
        if (rows.length != 10) return false;
        int[] next = new int[90];
        for (int r = 0; r < 10; r++) {
            int f = 0;
            for (char ch : rows[r].toCharArray()) {
                if (ch >= '1' && ch <= '9') {
                    f += ch - '0';
                } else {
                    int p = pieceOf(ch);
                    if (p == 0 || f > 8) return false;
                    next[r * 9 + f] = p;
                    f++;
                }
            }
            if (f != 9) return false;
        }
        boolean move = parts.length < 2 || parts[1].startsWith("w");
        java.util.Arrays.fill(sq, 0);
        System.arraycopy(next, 0, sq, 0, 90);
        redToMove = move;
        return true;
    }

    private static int pieceOf(char c) {
        boolean red = Character.isUpperCase(c);
        char k = Character.toLowerCase(c);
        int base;
        switch (k) {
            case 'r': base = R; break;
            case 'n': base = N; break;
            case 'b': base = B; break;
            case 'a': base = A; break;
            case 'k': base = K; break;
            case 'c': base = C; break;
            case 'p': base = P; break;
            default: return 0;
        }
        return red ? base : -base;
    }

    public static String pieceName(int p) {        if (p == 0) return "";
        String[] red = {"", "俥", "傌", "相", "仕", "帥", "炮", "兵"};
        String[] blk = {"", "車", "馬", "象", "士", "將", "砲", "卒"};
        return p > 0 ? red[p] : blk[-p];
    }

    public static String coord(int i) {
        return "" + (char) ('a' + file(i)) + (9 - rank(i));
    }
}

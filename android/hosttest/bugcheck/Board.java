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

    public List<Integer> genMoves(boolean red) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0 || isRed(p) != red) continue;
            genFrom(i, p, out);
        }
        return out;
    }

    /** 返回 from*90+to 列表（仅 pseudo-legal） */
    public List<Integer> genMovesPacked(boolean red) {
        List<Integer> raw = genMoves(red);
        return raw;
    }

    private void add(List<Integer> out, int from, int to) {
        int victim = sq[to];
        if (victim != 0 && isRed(victim) == isRed(sq[from])) return;
        out.add(from * 90 + to);
    }

    private void genFrom(int i, int p, List<Integer> out) {
        int f = file(i), r = rank(i);
        int ap = Math.abs(p);
        switch (ap) {
            case R:
                for (int d = 1; r - d >= 0; d++) { if (step(i, i - 9 * d, out)) break; }
                for (int d = 1; r + d <= 9; d++) { if (step(i, i + 9 * d, out)) break; }
                for (int d = 1; f - d >= 0; d++) { if (step(i, i - d, out)) break; }
                for (int d = 1; f + d <= 8; d++) { if (step(i, i + d, out)) break; }
                break;
            case N: {
                int[][] legs = {{-2, -1, -1, 0}, {-2, 1, -1, 0}, {2, -1, 1, 0}, {2, 1, 1, 0},
                                {-1, -2, 0, -1}, {1, -2, 0, -1}, {-1, 2, 0, 1}, {1, 2, 0, 1}};
                for (int[] m : legs) {
                    int nf = f + m[0], nr = r + m[1];
                    int lf = f + m[2], lr = r + m[3];
                    if (nf < 0 || nf > 8 || nr < 0 || nr > 9) continue;
                    if (sq[lr * 9 + lf] != 0) continue;
                    add(out, i, nr * 9 + nf);
                }
                break;
            }
            case B: {
                int[][] ds = {{-2, -2}, {-2, 2}, {2, -2}, {2, 2}};
                for (int[] m : ds) {
                    int nf = f + m[0], nr = r + m[1];
                    int ef = f + m[0] / 2, er = r + m[1] / 2;
                    if (nf < 0 || nf > 8 || nr < 0 || nr > 9) continue;
                    if (isRed(p) && nr < 5) continue;
                    if (!isRed(p) && nr > 4) continue;
                    if (sq[er * 9 + ef] != 0) continue;
                    add(out, i, nr * 9 + nf);
                }
                break;
            }
            case A: {
                int[][] ds = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
                for (int[] m : ds) {
                    int nf = f + m[0], nr = r + m[1];
                    if (nf < 3 || nf > 5) continue;
                    if (isRed(p)) { if (nr < 7 || nr > 9) continue; }
                    else { if (nr < 0 || nr > 2) continue; }
                    add(out, i, nr * 9 + nf);
                }
                break;
            }
            case K: {
                int[][] ds = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
                for (int[] m : ds) {
                    int nf = f + m[0], nr = r + m[1];
                    if (nf < 3 || nf > 5) continue;
                    if (isRed(p)) { if (nr < 7 || nr > 9) continue; }
                    else { if (nr < 0 || nr > 2) continue; }
                    add(out, i, nr * 9 + nf);
                }
                break;
            }
            case C:
                for (int[] dir : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
                    int dr = dir[0], df = dir[1];
                    boolean jumped = false;
                    int cr = r, cf = f;
                    while (true) {
                        cr += dr; cf += df;
                        if (cr < 0 || cr > 9 || cf < 0 || cf > 8) break;
                        int cur = cr * 9 + cf;
                        if (!jumped) {
                            if (sq[cur] == 0) add(out, i, cur);
                            else jumped = true;
                        } else {
                            if (sq[cur] != 0) { add(out, i, cur); break; }
                        }
                    }
                }
                break;
            case P: {
                if (isRed(p)) {
                    if (r - 1 >= 0) add(out, i, i - 9);
                    if (r <= 4) { if (f - 1 >= 0) add(out, i, i - 1); if (f + 1 <= 8) add(out, i, i + 1); }
                } else {
                    if (r + 1 <= 9) add(out, i, i + 9);
                    if (r >= 5) { if (f - 1 >= 0) add(out, i, i - 1); if (f + 1 <= 8) add(out, i, i + 1); }
                }
                break;
            }
        }
    }

    private boolean step(int from, int to, List<Integer> out) {
        int victim = sq[to];
        if (victim == 0) { add(out, from, to); return false; }
        if (isRed(victim) != isRed(sq[from])) add(out, from, to);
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
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0 || isRed(p) != byRed) continue;
            List<Integer> mv = new ArrayList<>();
            genFrom(i, p, mv);
            for (int m : mv) if (m % 90 == target) return true;
        }
        return false;
    }

    public int kingSq(boolean red) {
        int k = red ? K : -K;
        for (int i = 0; i < 90; i++) if (sq[i] == k) return i;
        return -1;
    }

    public boolean legal(int packed) {
        int from = packed / 90, to = packed % 90;
        int p = sq[from];
        if (p == 0 || isRed(p) != redToMove) return false;
        boolean reachable = false;
        for (int m : genMoves(isRed(p))) if (m == packed) { reachable = true; break; }
        if (!reachable) return false;
        sq[to] = p; sq[from] = 0;
        boolean bad = kingsFacing() || attacked(kingSq(isRed(p)), !isRed(p));
        sq[from] = p; sq[to] = 0;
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

    public static String pieceName(int p) {
        if (p == 0) return "";
        String[] red = {"", "俥", "傌", "相", "仕", "帥", "炮", "兵"};
        String[] blk = {"", "車", "馬", "象", "士", "將", "砲", "卒"};
        return p > 0 ? red[p] : blk[-p];
    }

    public static String coord(int i) {
        return "" + (char) ('a' + file(i)) + (9 - rank(i));
    }
}

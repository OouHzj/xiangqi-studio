package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 中文着法解码：炮二平五、马8进7、前车进一……
 * 红方文件从红右向左数（一..九），黑方从黑左向右数（1..9）；
 * 红方 rank0=黑底线、rank9=红底线，所以红 file = 9-n，黑 file = n-1。
 * 只返回合法着法（Board.legal），非法/不认识返回 0。
 */
public final class ChineseMove {
    private ChineseMove() {}

    public static int find(Board b, String s) {
        if (b == null || s == null) return 0;
        s = s.trim();
        if (s.length() < 4) return 0;
        boolean red = b.redToMove;
        int i = 0;
        char prefix = 0;
        if (isPrefix(s.charAt(0))) {
            prefix = s.charAt(0);
            i = 1;
        }
        if (i + 2 >= s.length()) return 0;
        char pc = s.charAt(i++);
        if (!pieceMatchesSide(pc, red)) return 0;
        int type = pieceType(pc);
        if (type == 0) return 0;
        char fc = 0;
        if (i < s.length() && num(s.charAt(i)) > 0) fc = s.charAt(i++);
        if (i + 1 >= s.length()) return 0;
        char ac = s.charAt(i++);
        char nc = s.charAt(i);
        int n = num(nc);
        if (n <= 0) return 0;
        if (ac != '进' && ac != '退' && ac != '平') return 0;

        int side = red ? 1 : -1;
        List<Integer> cand = new ArrayList<>();
        for (int k = 0; k < 90; k++) {
            int p = b.sq[k];
            if (p == 0 || (p > 0) != red || Math.abs(p) != type) continue;
            if (fc != 0 && Board.file(k) != mapFile(fc, side)) continue;
            cand.add(k);
        }
        if (cand.isEmpty()) return 0;
        if (prefix != 0) {
            int pick = prefixPick(cand, prefix, side);
            if (pick < 0) return 0;
            int v = cand.get(pick);
            cand.clear();
            cand.add(v);
        }

        for (int from : cand) {
            int fr = Board.rank(from), ff = Board.file(from);
            int tr, tf;
            if (ac == '平') {
                tf = mapFile(nc, side);
                tr = fr;
            } else {
                int dir = (ac == '进') ? (red ? -1 : 1) : (red ? 1 : -1);
                if (type == Board.N || type == Board.B || type == Board.A) {
                    tf = mapFile(nc, side);
                    int[] steps = type == Board.N ? new int[]{2, 1}
                            : type == Board.B ? new int[]{2} : new int[]{1};
                    for (int st : steps) {
                        tr = fr + dir * st;
                        int mv = move(b, from, tr, tf);
                        if (mv > 0) return mv;
                    }
                    continue;
                }
                tf = ff;
                tr = fr + dir * n;
            }
            int mv = move(b, from, tr, tf);
            if (mv > 0) return mv;
        }
        return 0;
    }

    private static int move(Board b, int from, int tr, int tf) {
        if (tr < 0 || tr > 9 || tf < 0 || tf > 8) return 0;
        int packed = from * 90 + (tr * 9 + tf);
        return b.legal(packed) ? packed : 0;
    }

    private static int prefixPick(List<Integer> cand, char prefix, int side) {
        // 前/后/中只在同一文件多子时用；按 rank 排序，红方 front=rank 小，黑方 front=rank 大。
        int bestFile = -1;
        int bestCount = 0;
        for (int f = 0; f < 9; f++) {
            int c = 0;
            for (int v : cand) if (Board.file(v) == f) c++;
            if (c > bestCount) {
                bestCount = c;
                bestFile = f;
            }
        }
        if (bestFile < 0) return -1;
        List<Integer> same = new ArrayList<>();
        for (int v : cand) if (Board.file(v) == bestFile) same.add(v);
        same.sort((a, b) -> {
            int ra = Board.rank(a), rb = Board.rank(b);
            return side > 0 ? Integer.compare(ra, rb) : Integer.compare(rb, ra);
        });
        if (same.size() < 2) return cand.indexOf(same.get(0));
        if (prefix == '前') return cand.indexOf(same.get(0));
        if (prefix == '后') return cand.indexOf(same.get(same.size() - 1));
        if (prefix == '中') return cand.indexOf(same.get(same.size() / 2));
        return -1;
    }

    private static boolean isPrefix(char c) {
        return c == '前' || c == '后' || c == '中';
    }

    private static boolean pieceMatchesSide(char c, boolean red) {
        if (red) return "帅帥仕相兵车車马馬炮砲".indexOf(c) >= 0;
        return "将將士象卒车車马馬炮砲".indexOf(c) >= 0;
    }

    private static int pieceType(char c) {
        switch (c) {
            case '帅': case '帥': case '将': case '將': return Board.K;
            case '仕': case '士': return Board.A;
            case '相': case '象': return Board.B;
            case '车': case '車': return Board.R;
            case '马': case '馬': return Board.N;
            case '炮': case '砲': return Board.C;
            case '兵': case '卒': return Board.P;
            default: return 0;
        }
    }

    private static int mapFile(char c, int side) {
        int n = num(c);
        if (n <= 0) return -1;
        return side > 0 ? 9 - n : n - 1;
    }

    private static int num(char c) {
        switch (c) {
            case '一': return 1;
            case '二': return 2;
            case '三': return 3;
            case '四': return 4;
            case '五': return 5;
            case '六': return 6;
            case '七': return 7;
            case '八': return 8;
            case '九': return 9;
            default:
                return (c >= '1' && c <= '9') ? c - '0' : 0;
        }
    }
}

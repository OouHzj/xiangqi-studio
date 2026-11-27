package hsh.ou.zz;

/** 中文着法生成（炮二平五 / 马8进7）。
 *  红方用汉字数字、从红方右手边数列 1..9；黑方用阿拉伯数字、从其右手边（图上的最左列）数列 1..9。
 *  车炮兵将走直线用「进/退 + 步数」，马相仕走斜线用「进/退 + 目标列」，横向一律「平 + 目标列」。
 *  同列有同类子时用 前/中/后 区分；不同列时源列号本身就是区分。 */
public final class Notation {
    private static final String CN = "一二三四五六七八九";

    /** from 必须是 b 当前局面里的一个子；b 不能被改动。 */
    public static String san(Board b, int from, int to) {
        int p = b.sq[from];
        if (p == 0) return "?";
        boolean red = p > 0;
        int kind = Math.abs(p);
        int fr = Board.rank(from), tr = Board.rank(to);
        String name = red ? redName(kind) : blackName(kind);
        String prefix = ambiguity(b, from, red, kind, name);
        if (prefix != null) name = prefix;
        else name = name + number(red, Board.file(from));

        String targetNum = number(red, Board.file(to));
        if (fr == tr) return name + "平" + targetNum;
        String dir = advanced(red, to) > advanced(red, from) ? "进" : "退";
        if (kind == Board.N || kind == Board.B || kind == Board.A) return name + dir + targetNum;
        int steps = Math.abs(tr - fr);
        return name + dir + (red ? cn(steps) : Integer.toString(steps));
    }

    /** 同一列上还有别的同类子时返回「前马」「二后车」这类前缀，否则 null。 */
    private static String ambiguity(Board b, int from, boolean red, int kind, String name) {
        int want = Board.file(from);
        int[] line = new int[5];
        int n = 0;
        for (int i = 0; i < 90 && n < line.length; i++) {
            if (b.sq[i] == (red ? kind : -kind) && Board.file(i) == want) line[n++] = i;
        }
        if (n < 2) return null;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if (advanced(red, line[j]) > advanced(red, line[i])) {
                    int t = line[i]; line[i] = line[j]; line[j] = t;
                }
            }
        }
        int pos = -1;
        for (int i = 0; i < n; i++) if (line[i] == from) pos = i;
        if (pos < 0) return null;
        if (n == 2) return (pos == 0 ? "前" : "后") + name;
        if (pos == 0) return "前" + name;
        if (pos == n - 1) return "后" + name;
        if (n == 3 && pos == 1) return "中" + name;
        return cn(pos + 1) + (pos <= (n - 1) / 2 ? "前" : "后") + name;
    }

    /** 越靠近对方底线越大。 */
    private static int advanced(boolean red, int i) {
        return red ? 9 - Board.rank(i) : Board.rank(i);
    }

    public static int numFor(boolean red, int file) {
        return red ? 9 - file : file + 1;
    }

    private static String number(boolean red, int file) {
        int n = numFor(red, file);
        return red ? cn(n) : Integer.toString(n);
    }

    private static String cn(int n) {
        if (n < 1 || n > 9) return Integer.toString(n);
        return String.valueOf(CN.charAt(n - 1));
    }

    public static String redName(int kind) {
        String[] n = {"", "车", "马", "相", "仕", "帅", "炮", "兵"};
        return n[kind];
    }

    public static String blackName(int kind) {
        String[] n = {"", "车", "马", "象", "士", "将", "炮", "卒"};
        return n[kind];
    }

    /** UCI 串（h2e2）-> packed(from*90+to)。文件 a..i 对应 0..8，rank 数字是 9-rank。 */
    public static int uciToPacked(String uci) {
        if (uci == null || uci.length() < 4) return -1;
        int ff = uci.charAt(0) - 'a';
        int fr = 9 - (uci.charAt(1) - '0');
        int tf = uci.charAt(2) - 'a';
        int tr = 9 - (uci.charAt(3) - '0');
        if (ff < 0 || ff > 8 || tf < 0 || tf > 8 || fr < 0 || fr > 9 || tr < 0 || tr > 9) return -1;
        return (fr * 9 + ff) * 90 + (tr * 9 + tf);
    }

    public static String packedToUci(int packed) {
        return Board.coord(packed / 90) + Board.coord(packed % 90);
    }

    private Notation() {}
}

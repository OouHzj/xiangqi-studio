package hsh.ou.zz;

/**
 * 把 UCI 的 {@code position} 命令解析成棋盘。
 *
 * <p>抽出来是为了能在宿主机上测：{@link JavaUci} 只是把结果塞进搜索引擎，解析规则本身是纯逻辑。
 *
 * <p>两条硬规矩（都是真机上`「?」候选`那个 bug 换来的）：
 * <ul>
 *   <li>{@code moves} 必须**逐步合法**。只判断"起点有子"是不够的：把上个局面的着法串硬塞进新局面，
 *       盘面会被改成一个谁也没算过的局面，走子方还会翻错，上层拿到的候选在真棋盘上根本不合法。</li>
 *   <li>碰到第一个非法着法就停下，保留已经正确应用的前缀，不去猜后面的。</li>
 * </ul>
 */
public final class PositionCmd {

    public static final String START_FEN =
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1";

    private PositionCmd() {
    }

    public static Board parse(String cmd) {
        return parse(cmd, null);
    }

    /**
     * @param applied 非 null 时，把实际应用了几步着法写进 {@code applied[0]}（0 表示没吃到 moves）
     * @return 解析失败返回 null（调用方保持原局面不动）
     */
    public static Board parse(String cmd, int[] applied) {
        if (applied != null && applied.length > 0) {
            applied[0] = 0;
        }
        if (cmd == null) return null;
        String body = cmd.trim();
        if (!body.startsWith("position")) return null;
        body = body.substring("position".length()).trim();

        String fen;
        String moves = "";
        if (body.startsWith("startpos")) {
            fen = START_FEN;
            String rest = body.substring("startpos".length()).trim();
            if (rest.startsWith("moves")) moves = rest.substring("moves".length()).trim();
        } else if (body.startsWith("fen")) {
            String after = body.substring("fen".length()).trim();
            int mi = after.indexOf(" moves");
            if (mi >= 0) {
                fen = after.substring(0, mi).trim();
                moves = after.substring(mi + " moves".length()).trim();
            } else {
                fen = after;
            }
        } else {
            return null;
        }

        Board b = new Board();
        if (!b.fromFen(fen)) return null;
        if (moves.isEmpty()) return b;

        int n = 0;
        for (String mv : moves.split("\\s+")) {
            if (mv.isEmpty()) continue;
            int packed = XqSearch.uciToPacked(mv);
            if (packed < 0 || !b.legal(packed)) break;
            b.make(packed);
            n++;
        }
        if (applied != null && applied.length > 0) {
            applied[0] = n;
        }
        return b;
    }
}

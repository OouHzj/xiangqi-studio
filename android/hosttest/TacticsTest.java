import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

/**
 * 战术闸门：几条"答案唯一、可以手推"的局面。
 *
 * <p>目的不是测棋力，而是防**战术能力倒退**：改了评估/搜索之后，连一步杀和吃白子都看不出来，
 * 那是硬伤。平均层数（`XqBench`）看不出这种事。
 *
 * <p>断言只看两类东西：
 * <ul>
 *   <li>一步杀 → `score mate 1`（不指定具体哪一步，杀法可能不止一种）；</li>
 *   <li>吃白子 → 首选必须是那一手（几何上唯一的高价值免费吃子）。</li>
 * </ul>
 */
/**
 * 战术闸门：4 条题目（一步杀 / 吃白子 / 不吃有保护的子 / 抢唯一得子手）。
 *
 * <p><b>定位说明</b>：这些题在 50 ms 限时内也能全过（第 190 轮实测），**只能防"排序退化"，
 * 测不出棋力强弱**。要评估强度请看 {@code MidgameBenchTest}（真实中局的深度/节点/耗时），
 * 别再往这里加"手写残局"——第 227–228 轮试过 6 个，全是一步杀。
 */
public class TacticsTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static Board board(String fen) {
        Board b = new Board();
        if (!b.fromFen(fen)) throw new IllegalArgumentException("bad fen: " + fen);
        return b;
    }

    static int sq(int row, int file) {
        return row * 9 + file;
    }

    /**
     * 一步杀。不指定"该走哪一步"——杀法可能不止一种；而是**把引擎选的这步走下去**，
     * 看对面是不是真的被将死。这样断言与具体杀法无关，也不会把引擎的怪招当错。
     */
    static void mateInOne() {
        // 行 0: 4k4（黑将 e0）／行 1: 1R7（俥 b1）／行 2: R8（俥 a2）／行 9: 3K5（帅 e9）
        String fen = "4k4/1R7/R8/9/9/9/9/9/9/3K5 w - - 0 1";
        XqSearch s = new XqSearch(null);
        s.setBoard(board(fen));
        s.setMultiPv(1);
        XqSearch.Result r = search(s, 5);
        check("mate1-depth", r.depth <= 4, "depth=" + r.depth);   // 一步杀不该搜到深层才发现
        check("mate1-found", r.bestScore() > XqSearch.MATE - 1000,
                "best=" + r.best() + " score=" + r.bestScore());
        Board after = board(fen);
        int m = Notation.uciToPacked(r.moves.get(0));
        check("mate1-move-legal", m > 0 && after.legal(m), "move=" + r.moves.get(0));
        after.make(m);
        String over = hsh.ou.zz.GameState.over(after, 1);
        // 象棋里"困毙"也算赢，所以两种结论都接受；关键是这一步走完对方确实没棋可走
        check("mate1-actually-ends", over != null
                && (over.contains("将死") || over.contains("困毙")), "over=" + over);
    }

    /**
     * 吃白子：黑馬在 a6 无人保护，红俥在 a1，同一列中间全空。
     * 帅放在 a9、将放在 e0（不在同一列），避免"将帅照面"这种非法局面干扰搜索。
     */
    static void freeCapture() {
        String fen = "4k4/9/9/n8/9/9/9/9/R8/K8 w - - 0 1";
        XqSearch s = new XqSearch(null);
        s.setBoard(board(fen));
        s.setMultiPv(1);
        XqSearch.Result r = search(s, 5);
        int expected = sq(8, 0) * 90 + sq(3, 0);   // a1 → a6（吃馬）
        check("capture-free-horse", r.moves.get(0).equals(Notation.packedToUci(expected)),
                "got=" + r.moves.get(0) + " want=" + Notation.packedToUci(expected));
        check("capture-free-score", r.bestScore() >= 300, "score=" + r.bestScore());
    }

    /** 不该吃：黑馬身后有黑車守着同一列，吃了会被反吃。 */
    static void defendedCapture() {
        String fen = "r3k4/9/9/n8/9/9/9/9/R8/K8 w - - 0 1";
        XqSearch s = new XqSearch(null);
        s.setBoard(board(fen));
        s.setMultiPv(1);
        XqSearch.Result r = search(s, 6);
        int capture = sq(8, 0) * 90 + sq(3, 0);
        check("capture-defended-avoided", !r.moves.get(0).equals(Notation.packedToUci(capture)),
                "engine picked " + r.moves.get(0));
    }

    /**
     * 0 = 按深度搜（默认）；>0 = 按时间搜（模拟"时间紧张"）。
     *
     * <p><b>局限</b>：这三条战术在 50ms 内也能过（第 190 轮实测），只能防"排序退化"，
     * 区分不了棋力提升。要测强度得补多步组合 / 弃子 / 闷宫杀这类局面，见 docs/engine.md「已知局限」。
     */
    static long timeMs = 0;

    static XqSearch.Result search(XqSearch s, int depth) {
        return timeMs > 0 ? s.searchSync(64, timeMs) : s.searchSync(depth, 60000L);
    }

    /**
     * 第二档：不是"一步杀"，而是**必须抓住唯一得子机会**。
     *
     * <p>局面由固定 FEN 给出（车在 e4、黑马在 e7 且无保护、双方帅将各在自己底线），
     * 唯一正确选择是吃马；搜索若被浅层噪声带偏就会去走别的。
     */
    static void hardCapture() {
        XqSearch s = new XqSearch(null);
        s.setFen("4k4/9/9/9/4R4/9/9/4n4/9/4K4 w - - 0 1");
        s.setMultiPv(1);
        XqSearch.Result r = search(s, 6);
        String best = r.best();
        int to = best.isEmpty() ? -1 : hsh.ou.zz.Notation.uciToPacked(best) % 90;
        check("hard-capture-target", to == 67, "best=" + best + " score=" + r.bestScore());
        check("hard-capture-score", r.bestScore() > 300, "score=" + r.bestScore());

        // PV 合法性：返回的整条主变必须能逐步走通（浅层/深层都不能出现"不合法着法"）
        hsh.ou.zz.Board pb = new hsh.ou.zz.Board();
        pb.fromFen("4k4/9/9/9/4R4/9/9/4n4/9/4K4 w - - 0 1");
        int applied = 0;
        boolean allLegal = true;
        for (String uci : s.principalVariation(0)) {
            int packed = hsh.ou.zz.Notation.uciToPacked(uci);
            if (!pb.legal(packed)) { allLegal = false; break; }
            pb.make(packed);
            applied++;
        }
        check("pv-legal", allLegal, "在第 " + (applied + 1) + " 步不合法");
        check("pv-length", applied >= 2, "只走了 " + applied + " 步");
    }

    public static void main(String[] args) {
        if (args.length > 0) {
            try { timeMs = Long.parseLong(args[0]); } catch (NumberFormatException ignore) { }
        }
        mateInOne();
        hardCapture();
        freeCapture();
        defendedCapture();
        if (fails > 0) {
            System.out.println("TACTICS_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("TACTICS_PASS");
    }
}

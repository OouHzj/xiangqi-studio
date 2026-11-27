package hsh.ou.zz;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.List;

/** 非线性着法树：每个节点记一步棋，同一父节点下可以挂多条变着。当前指针决定盘上局面。 */
public final class GameTree {

    /** 节点标记位：这一手是从开局库点下来的。 */
    public static final int FLAG_BOOK = 1;
    public static final class Node {
        public final int packed;
        public final Node parent;
        private final int depth;
        public final List<Node> children = new ArrayList<>();
        public String san = "";
        public String comment = "";
        /** 本步吃掉的子（0 = 没吃子），回退时要把还原。 */
        public int captured;
        /** 导航面板里的标记位。 */
        public int flag;
        /** 开局库分数（cp）；来自库的着法才有。 */
        public int score;
        /** 本局面分析时引擎给的分（红方视角 cp）+ 层数；0/-1 表示还没测过。 */
        public int engineCp;
        public int engineDepth = -1;
        /** 从这个局面出发，引擎的首选着法（UCI）；null = 没测过。用来判断"下一手是不是引擎首选"。 */
        public String engineBest;
        /** 这一次分析的诊断：置换命中率（-1 = 未报）与搜索节点数。 */
        public int engineTt = -1;
        public long engineNodes;

        Node(int packed, Node parent) {
            this.packed = packed;
            this.parent = parent;
            depth = parent == null ? 0 : parent.depth + 1;
        }

        public boolean isRoot() { return parent == null; }

        public int depth() {
            return depth;
        }

        /** 在兄弟中的序号，0 = 主变。 */
        public int index() {
            if (parent == null) return 0;
            return parent.children.indexOf(this);
        }
    }

    public final Node root = new Node(-1, null);
    public Node cur = root;
    public final Board board = new Board();
    /** 重放起点（载入自定义局面后由 {@link #syncRoot()} 更新）。 */
    private String rootFen = board.fen();

    /** 从根到当前的**着法**节点（不含根）。手数请用 {@link #plies()}，别再自己算。 */
    public List<Node> path() {
        List<Node> out = new ArrayList<>(cur.depth);
        for (Node n = cur; !n.isRoot(); n = n.parent) out.add(n);
        java.util.Collections.reverse(out);
        return out;
    }

    /** 从根经过当前变着，再沿第一子节点延伸到叶。 */
    public List<Node> currentLine() {
        List<Node> line = path();
        line.add(0, root);
        Node n = cur;
        while (!n.children.isEmpty()) {
            n = n.children.get(0);
            line.add(n);
        }
        return line;
    }

    /** 从根到当前的 UCI 串列表，开局库匹配用。 */
    /** 已走手数（主/变着都按当前路径算）。UI 里一律用它，避免又出现 `size()-1` 的差一错误。 */
    public int plies() {
        return cur.depth;
    }

    public List<String> uciPath() {
        List<String> out = new ArrayList<>();
        for (Node n : path()) out.add(Notation.packedToUci(n.packed));
        return out;
    }

    /** 走一步：已存在的变着就直接跳过去，否则挂新节点。非法返回 false。 */
    public boolean play(int packed) {
        if (!board.legal(packed)) return false;
        Node hit = childWith(packed);
        if (hit != null) {
            board.make(packed);
            cur = hit;
            return true;
        }
        Node n = new Node(packed, cur);
        n.san = Notation.san(board, packed / 90, packed % 90);
        n.captured = board.sq[packed % 90];
        board.make(packed);
        cur.children.add(n);
        cur = n;
        return true;
    }

    public Node childWith(int packed) {
        for (Node c : cur.children) if (c.packed == packed) return c;
        return null;
    }

    /**
     * 连着走一串着法（把引擎主变落到树上）。
     *
     * <p>走到第一个非法着法就停，已经走掉的前缀保留——这样"主变第 3 步开始不合法"时，
     * 用户至少被送到能到的那一步，而不是整段失败。
     *
     * @return 实际走了几步
     */
    public int playAll(List<Integer> moves) {
        if (moves == null) return 0;
        int n = 0;
        for (Integer m : moves) {
            if (m == null || !play(m)) break;
            n++;
        }
        return n;
    }

    public boolean back() {
        if (cur == root) return false;
        board.unmake(cur.packed, cur.captured);
        cur = cur.parent;
        return true;
    }

    public boolean forward() {
        if (cur.children.isEmpty()) return false;
        Node n = cur.children.get(0);
        if (!board.legal(n.packed)) return false;
        board.make(n.packed);
        cur = n;
        return true;
    }

    public void first() {
        while (back()) { }
    }

    public void last() {
        while (forward()) { }
    }

    /** 跳到树里任意节点：先退到两者的公共祖先，再沿目标链前进。 */
    public boolean gotoNode(Node target) {
        if (target == null || target == cur) return target == cur;
        java.util.Set<Node> upstream = new java.util.HashSet<>();
        for (Node n = target; n != null; n = n.parent) upstream.add(n);
        Node common = cur;
        while (common != null && !upstream.contains(common)) common = common.parent;
        if (common == null) return false;
        while (cur != common) back();
        List<Node> chain = new ArrayList<>();
        for (Node n = target; n != common; n = n.parent) chain.add(n);
        java.util.Collections.reverse(chain);
        for (Node step : chain) {
            if (step.parent != cur || !board.legal(step.packed)) return false;
            board.make(step.packed);
            cur = step;
        }
        return cur == target;
    }

    public static boolean isAncestor(Node a, Node b) {
        for (Node n = b; n != null; n = n.parent) if (n == a) return true;
        return false;
    }

    /** 删除当前节点及其整个子树，指针回到父节点。 */
    public boolean deleteCurrent() {
        if (cur == root) return false;
        Node p = cur.parent;
        board.unmake(cur.packed, cur.captured);
        p.children.remove(cur);
        cur = p;
        return true;
    }

    public void newGame() {
        root.children.clear();
        clearRootEval();
        cur = root;
        board.reset();
        rootFen = board.fen();
    }

    /** 主变：从当前节点沿第一个孩子一直走到底。 */
    public List<Node> mainLine() {
        List<Node> out = new ArrayList<>();
        Node n = cur;
        while (!n.children.isEmpty()) {
            n = n.children.get(0);
            out.add(n);
        }
        return out;
    }

    /** 当前局面在本局主路径上已经出现的次数（三次判和）。 */
    public int repetitionCount() {
        return repetition().count;
    }

    /**
     * 距上一次吃子已经走了多少个半步（"六十回合无吃子"判和用）。
     *
     * <p>吃子记录在节点上（{@code captured}），所以从当前节点往上走，遇到吃子就停。
     */
    public int pliesSinceCapture() {
        int n = 0;
        for (Node p = cur; p != null && !p.isRoot(); p = p.parent) {
            if (p.captured != 0) break;
            n++;
        }
        return n;
    }

    /** 根局面的 FEN。载入自定义局面后必须调 {@link #syncRoot()}，
     * 否则"重复几次"会拿标准开局去重放，结论全错。
     */
    public String rootFen() {
        return rootFen;
    }

    /** 载入/编辑根局面后调用，把当前盘面记成重放起点。 */
    public void syncRoot() {
        String fen = board.fen();
        if (!fen.equals(rootFen)) clearRootEval();
        rootFen = fen;
    }

    private void clearRootEval() {
        root.engineDepth = -1;
        root.engineCp = 0;
        root.engineBest = null;
        root.engineTt = -1;
        root.engineNodes = 0;
    }

    /**
     * 当前局面已经重复时给出结论（长将判负 / 和棋）；没到三次返回 null。
     *
     * <p>规则依据：一方连续将军形成局面循环（长将），中国象棋判**将军方负**；
     * 双方都在长将则判和。只看"重复了几次"是分不出这两种情况的，必须逐手看有没有将军。
     */
    public String repetitionVerdict() { return repetitionVerdict(GameState.RULE_CN); }

    /** 同 {@link #repetitionVerdict()}，但按指定棋规给结论（第 691 轮）。 */
    public String repetitionVerdict(int rule) {
        Repetition r = repetition();
        return r.checks == null ? null : GameState.verdict(r.red, r.checks, 0, rule);
    }

    // Only retain the currently queried position. Editors can change the public board in place.
    private Repetition lastRepetition;

    private Repetition repetition() {
        if (lastRepetition == null || !lastRepetition.matches(cur, rootFen, board)) {
            lastRepetition = new Repetition(cur, rootFen, board, path());
        }
        return lastRepetition;
    }

    private static final class Repetition {
        final Node node;
        final String rootFen;
        final boolean redToMove;
        final int[] squares;
        int count;
        boolean[] red;
        boolean[] checks;

        boolean matches(Node current, String root, Board board) {
            return node == current && rootFen.equals(root) && redToMove == board.redToMove
                    && java.util.Arrays.equals(squares, board.sq);
        }

        Repetition(Node current, String root, Board board, List<Node> path) {
            node = current;
            rootFen = root;
            redToMove = board.redToMove;
            squares = board.sq.clone();
            Board probe = new Board();
            if (!probe.fromFen(root)) { count = 1; return; }
            int last = -1, previous = -1, start = -1;
            for (int ply = 0; ; ply++) {
                if (probe.redToMove == redToMove && java.util.Arrays.equals(probe.sq, squares)) {
                    count++;
                    start = previous;
                    previous = last;
                    last = ply;
                }
                if (ply == path.size()) break;
                int move = path.get(ply).packed;
                if (!probe.legal(move)) return;
                probe.make(move);
            }
            if (start < 0) return;
            // The last three matches start on exactly this board, even beyond the 16th repetition.
            System.arraycopy(squares, 0, probe.sq, 0, squares.length);
            probe.redToMove = redToMove;
            red = new boolean[path.size() - start];
            checks = new boolean[red.length];
            for (int i = 0; i < red.length; i++) {
                red[i] = probe.redToMove;
                probe.make(path.get(start + i).packed);
                int king = probe.kingSq(probe.redToMove);
                checks[i] = king >= 0 && probe.attacked(king, red[i]);
            }
        }
    }

    /** 把当前树导出成一行一行的文本记录：id|parent|uci|san|comment */
    public String export() {
        StringBuilder sb = new StringBuilder();
        // 头一行记根局面：自定义 FEN 开局的棋谱，只存着法会还原错
        sb.append("#fen|").append(rootFen).append('\n');
        write(sb);
        return sb.toString();
    }

    /**
     * 读回 {@link #export()} 产出的文本（`id|parent|uci|san|comment`，根节点 id = 0）。
     *
     * <p>规则：非法着法/坏行**跳过它和它的整棵子树**，不因为一行脏数据把整份棋谱废掉；
     * 返回值是真正建出来的节点数，调用方据此提示"读到 N 步"。
     */
    public int importText(String text) {
        newGame();
        if (text == null) return 0;
        Map<Integer, List<RecordRow>> kids = new HashMap<>();
        Set<Integer> ids = new HashSet<>();
        for (String line : text.split("\n")) {
            String s = line.trim();
            if (s.isEmpty()) continue;
            if (s.startsWith("#fen|")) {
                String fen = s.substring(5).trim();
                Board b = new Board();
                if (b.fromFen(fen)) {
                    System.arraycopy(b.sq, 0, board.sq, 0, 90);
                    board.redToMove = b.redToMove;
                    rootFen = board.fen();
                }
                continue;
            }
            String[] f = s.split("\\|", 7);
            if (f.length < 3) continue;
            int id, parent;
            try {
                id = Integer.parseInt(f[0].trim());
                parent = Integer.parseInt(f[1].trim());
            } catch (NumberFormatException e) {
                continue;
            }
            if (id <= 0 || parent < 0 || parent == id || !ids.add(id)) continue;
            String comment = f.length >= 5 ? f[4] : "";
            String flag = f.length >= 6 ? f[5].trim() : "0";
            String score = f.length >= 7 ? f[6].trim() : "0";
            kids.computeIfAbsent(parent, key -> new ArrayList<>())
                    .add(new RecordRow(id, f[2].trim(), comment, flag, score));
        }
        int applied = 0;
        ArrayDeque<Iterator<RecordRow>> stack = new ArrayDeque<>();
        stack.push(kids.getOrDefault(0, Collections.emptyList()).iterator());
        while (!stack.isEmpty()) {
            Iterator<RecordRow> siblings = stack.peek();
            if (!siblings.hasNext()) {
                stack.pop();
                if (!stack.isEmpty()) back();
                continue;
            }
            RecordRow row = siblings.next();
            int packed = Notation.uciToPacked(row.uci);
            if (packed <= 0 || !play(packed)) continue;
            if (!row.comment.isEmpty()) cur.comment = row.comment;
            try {
                cur.flag = Integer.parseInt(row.flag);
                cur.score = Integer.parseInt(row.score);
            } catch (NumberFormatException ignored) {
                // 坏标记不影响合法着法。
            }
            applied++;
            stack.push(kids.getOrDefault(row.id, Collections.emptyList()).iterator());
        }
        return applied;
    }

    private static final class RecordRow {
        final int id;
        final String uci, comment, flag, score;

        RecordRow(int id, String uci, String comment, String flag, String score) {
            this.id = id;
            this.uci = uci;
            this.comment = comment;
            this.flag = flag;
            this.score = score;
        }
    }

    private static final class ExportBranch {
        final Iterator<Node> children;
        final int id;

        ExportBranch(Node node, int id) {
            this.children = node.children.iterator();
            this.id = id;
        }
    }

    private void write(StringBuilder sb) {
        int nextId = 1;
        ArrayDeque<ExportBranch> stack = new ArrayDeque<>();
        stack.push(new ExportBranch(root, 0));
        while (!stack.isEmpty()) {
            ExportBranch branch = stack.peek();
            if (!branch.children.hasNext()) {
                stack.pop();
                continue;
            }
            Node child = branch.children.next();
            int id = nextId++;
            sb.append(id).append('|').append(branch.id).append('|')
              .append(Notation.packedToUci(child.packed)).append('|')
              .append(child.san).append('|')
              .append(child.comment.replace("\n", " ").replace("|", "/")).append('|')
              .append(child.flag).append('|').append(child.score).append('\n');
            stack.push(new ExportBranch(child, id));
        }
    }
}

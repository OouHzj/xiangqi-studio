package hsh.ou.zz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 纯 Java 中国象棋搜索核心：不依赖 Android，可以在宿主机上直接单测。
 *
 * <p>算法：迭代加深 + Zobrist 增量哈希 + 置换表 + α-β + PVS 空窗试探 +
 * 杀手着法排序 + 静态搜索（吃子延伸）+ MVV-LVA。
 * 评估 = 子力 + 位置表 + 仕相完整性；将死/困毙一律判负（象棋规则里困毙也输）。
 *
 * <p>时间控制：每 256 个节点检查一次 deadline，超时就丢弃本轮未完成的迭代，保住上一轮的结论。
 */
public final class XqSearch {

    public static final int MATE = 30000;
    private static final int MAX_PLY = 64;
    /** 超过这个分数就按“杀”处理，存表时要按 ply 校正。 */
    private static final int MATE_BOUND = MATE - 1000;
    /** go depth 没带 movetime 时的默认思考上限：纯 Java 引擎深搜很慢，绝不能挂死 UI。 */
    public static final long DEFAULT_MS = 5000L;
    /** 期望窗口开关（对比基准时置 false）。 */
    public static boolean ASPIRATION = true;

    /** 期望窗口半宽（cp），由质量档位决定；默认 80。 */
    public static int ASPIRATION_HALF = 80;
    /** 空着裁剪开关（调参/回滚用）。 */

    /** 精确 MultiPV：候选都用全窗口搜（分更准、更慢）。 */
    public static boolean EXACT_MULTIPV = false;

    /** 搜索过程中的输出口，行格式与 UCI 一致，方便上层复用同一套解析。 */
    public interface Sink {
        void onInfo(String line);

        void onBestMove(String move, String ponder);
    }

    /** 一次同步搜索的结果。 */
    public static final class Result {
        public final List<String> moves;
        public final List<Integer> scores;
        public final int depth;
        public final long nodes;
        public final long millis;
        /** 迭代加深过程中相邻两层根分数差的最大值（cp）。 */
        public final int maxJump;

        Result(List<String> moves, List<Integer> scores, int depth, long nodes, long millis, int maxJump) {
            this.moves = moves;
            this.scores = scores;
            this.depth = depth;
            this.nodes = nodes;
            this.millis = millis;
            this.maxJump = maxJump;
        }

        public boolean hasMove() { return !moves.isEmpty(); }

        public String best() { return moves.isEmpty() ? "" : moves.get(0); }

        public int bestScore() { return scores.isEmpty() ? 0 : scores.get(0); }
    }

    // ------------------------------------------------------------------ 状态

    private final Board pos = new Board();
    private final Sink sink;

    private volatile boolean stop;
    private volatile Thread owner;

    private long deadlineNanos = Long.MAX_VALUE;
    private long nodes;
    private int maxJump;
    /** 置换表命中统计：给界面/日志一个"算得快不快"的依据。 */
    private long ttProbes;
    private long ttHits;
    private long startNanos = System.nanoTime();
    private long key;

    private int seldepth;
    private final long[] histKeys = new long[MAX_PLY + 8];

    private int[] rootMoves = new int[0];
    private int[] rootScores = new int[0];
    private String[] rootPv = new String[0];
    private int multiPv = 3;

    // 置换表
    private static final int TT_BITS = 18;
    private static final int TT_SIZE = 1 << TT_BITS;
    private static final int TT_MASK = TT_SIZE - 1;
    private static final byte FLAG_EXACT = 1, FLAG_LOWER = 2, FLAG_UPPER = 3;
    private final long[] ttKey = new long[TT_SIZE];
    private final int[] ttMove = new int[TT_SIZE];
    private final int[] ttScore = new int[TT_SIZE];
    private final byte[] ttDepth = new byte[TT_SIZE];
    private final byte[] ttFlag = new byte[TT_SIZE];

    // 杀手着法：同层两个“安静但很好”的着法
    private final int[][] killer = new int[MAX_PLY + 4][2];
    // history 启发式：from*90+to → 累积得分，用来给安静着法排序
    private final int[] history = new int[8100];

    // 每层独占一段着法缓冲，避免每个节点都新建数组
    private static final int SLOT = Board.MAX_MOVES;
    private static final int SLOTS = MAX_PLY + 24;
    private final int[] moveBuf = new int[SLOTS * SLOT];
    private final int[] scoreBuf = new int[SLOTS * SLOT];

    // Zobrist
    private static final long[][] ZOB = new long[15][90];
    private static final long ZOB_SIDE;

    static {
        java.util.Random rnd = new java.util.Random(0x5851F42D4C957F2DL);
        for (int p = 0; p < 15; p++) {
            for (int i = 0; i < 90; i++) ZOB[p][i] = rnd.nextLong();
        }
        ZOB_SIDE = rnd.nextLong();
    }

    public XqSearch(Sink sink) { this.sink = sink; }

    // ------------------------------------------------------------------ 局面

    public synchronized void setBoard(Board b) {
        System.arraycopy(b.sq, 0, pos.sq, 0, 90);
        pos.redToMove = b.redToMove;
        key = computeKey();
    }

    public synchronized void setFen(String fen) {
        Board b = new Board();
        if (b.fromFen(fen)) setBoard(b);
    }

    public synchronized Board snapshot() {
        Board b = new Board();
        System.arraycopy(pos.sq, 0, b.sq, 0, 90);
        b.redToMove = pos.redToMove;
        return b;
    }

    public synchronized String fen() { return pos.fen(); }

    public void setMultiPv(int n) { multiPv = Math.max(1, Math.min(10, n)); }

    /** 清空置换表与杀手着法（换局面重开一局时用得上）。 */
    public void clearTables() {
        java.util.Arrays.fill(ttKey, 0L);
        java.util.Arrays.fill(ttFlag, (byte) 0);
        java.util.Arrays.fill(history, 0);
        for (int[] k : killer) { k[0] = 0; k[1] = 0; }
    }

    private long computeKey() {
        return keyOf(pos.sq, pos.redToMove);
    }

    /** 任意盘面的 Zobrist（主变回放要用，不能只认当前 pos）。 */
    static long keyOf(int[] sq, boolean redToMove) {
        long k = redToMove ? ZOB_SIDE : 0L;
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p != 0) k ^= ZOB[p + 7][i];
        }
        return k;
    }

    // ------------------------------------------------------------------ 异步入口

    /** 异步搜索：结果通过 Sink 输出。再次调用会自动顶掉上一轮。 */
    public void go(int maxDepth, long movetimeMs) {
        final int depth = maxDepth > 0 ? Math.min(maxDepth, MAX_PLY) : MAX_PLY;
        final long ms = movetimeMs > 0 ? movetimeMs : DEFAULT_MS;
        stop = false;
        nodes = 0;
        ttProbes = 0;
        ttHits = 0;
        seldepth = 0;
        startNanos = System.nanoTime();
        deadlineNanos = startNanos + ms * 900_000L;

        Thread t = new Thread(() -> {
            Result r = run(depth);
            if (Thread.currentThread() != owner || sink == null) return;
            sink.onBestMove(r.best(), r.moves.size() > 1 ? r.moves.get(1) : "");
        }, "xq-search");
        owner = t;
        t.setDaemon(true);
        t.start();
    }

    public void stop() { stop = true; }

    // ------------------------------------------------------------------ 同步入口（单测用）

    /** 同步跑一次搜索，返回结果；不触发 Sink。 */
    public Result searchSync(int depth, long movetimeMs) {
        stop = false;
        nodes = 0;
        ttProbes = 0;
        ttHits = 0;
        seldepth = 0;
        startNanos = System.nanoTime();
        deadlineNanos = startNanos + (movetimeMs > 0 ? movetimeMs : DEFAULT_MS) * 900_000L;
        owner = Thread.currentThread();
        return run(depth > 0 ? Math.min(depth, MAX_PLY) : MAX_PLY);
    }

    // ------------------------------------------------------------------ 主搜索

    private Result run(int maxDepth) {
        int[] bestMoves = new int[0];
        int[] bestScores = new int[0];
        String[] bestPv = new String[0];
        int reached = 0;

        // 根着法排序表：上一轮每个着法得多少分，这一轮就先搜高分的
        final int[] prevScore = new int[8100];
        int prevBest = -MATE;
        boolean havePrev = false;
        for (int d = 1; d <= maxDepth; d++) {
            int[] moves;
            int[] scores = new int[0];
            // 期望窗口：第 5 层起用上一轮最佳分 ±40cp；落在窗口外就全窗口重算一次
            int lo = -MATE, hi = MATE;
            boolean aspire = ASPIRATION && havePrev && d >= 5 && prevBest > -MATE_BOUND && prevBest < MATE_BOUND;
            if (aspire) {
                lo = prevBest - ASPIRATION_HALF;
                hi = prevBest + ASPIRATION_HALF;
            }
            for (int attempt = 0; ; attempt++) {
                synchronized (pos) {
                    moves = legalRootMoves();
                    if (moves.length == 0) break;
                    sortRootByPrev(moves, prevScore);
                    int want = Math.min(Math.max(1, multiPv), moves.length);
                    scores = new int[moves.length];
                    histKeys[0] = key;   // 根局面入历史，重复检测才有基准
                    int alpha = lo;
                    for (int i = 0; i < moves.length; i++) {
                        int m = moves[i];
                        int cap = pos.sq[m % 90];
                        doMake(m);
                        int sc = -negamax(d - 1, 1, -hi, EXACT_MULTIPV ? -lo : -alpha);
                        doUnmake(m, cap);

                        if (aborted()) break;
                        scores[i] = sc;
                        prevScore[m] = sc;
                        if (i < want && sc > alpha) alpha = sc;
                    }
                }
                if (aborted()) break;
                if (!aspire || attempt > 0) break;
                // 最佳分跑出窗口 → 换成全窗口再算一次
                int bestSc = -MATE;
                for (int i = 0; i < Math.min(Math.max(1, multiPv), scores.length); i++) {
                    bestSc = Math.max(bestSc, scores[i]);
                }
                if (bestSc > lo && bestSc < hi) break;
                lo = -MATE;
                hi = MATE;
            }
            if (aborted()) break;
            if (scores.length == 0) break;   // 无合法着法（或首轮就被打断）

            Integer[] order = new Integer[moves.length];
            for (int i = 0; i < order.length; i++) order[i] = i;
            final int[] sc = scores;
            java.util.Arrays.sort(order, (a, b) -> Integer.compare(sc[b], sc[a]));

            int n = Math.min(Math.max(1, multiPv), moves.length);
            int[] tm = new int[n];
            int[] ts = new int[n];
            String[] tp = new String[n];
            for (int i = 0; i < n; i++) {
                tm[i] = moves[order[i]];
                ts[i] = scores[order[i]];
                tp[i] = packedToUci(moves[order[i]]);
            }
            bestMoves = tm;
            bestScores = ts;
            bestPv = tp;
            rootMoves = tm;
            rootScores = ts;
            rootPv = tp;
            reached = d;
            // 记录相邻两层的分数跳变（不稳定时它会很大，调参时能当第二个观测量）
            if (havePrev) maxJump = Math.max(maxJump, Math.abs(ts[0] - prevBest));
            prevBest = ts[0];
            havePrev = true;
            emitInfo(d);
            if (d >= maxDepth) break;
            if (System.nanoTime() > deadlineNanos) break;
            if (Math.abs(ts[0]) > MATE_BOUND) break;
        }

        List<String> outMoves = new ArrayList<>();
        List<Integer> outScores = new ArrayList<>();
        if (bestMoves.length > 0) {
            for (int i = 0; i < bestMoves.length; i++) {
                outMoves.add(packedToUci(bestMoves[i]));
                outScores.add(bestScores[i]);
            }
        } else {
            List<String> legal = new ArrayList<>();
            synchronized (pos) {
                for (int m : legalRootMoves()) legal.add(packedToUci(m));
            }
            if (!legal.isEmpty()) {
                outMoves.add(legal.get(0));
                outScores.add(0);
            }
        }
        long millis = (System.nanoTime() - startNanos) / 1_000_000L;
        return new Result(Collections.unmodifiableList(outMoves),
                Collections.unmodifiableList(outScores), reached, nodes, millis, maxJump);
    }

    private void emitInfo(int depth) {
        if (sink == null) return;
        for (int i = 0; i < rootMoves.length; i++) {
            int s = rootScores[i];
            StringBuilder sb = new StringBuilder("info depth ").append(depth)
                    .append(" seldepth ").append(Math.max(depth, seldepth))
                    .append(" multipv ").append(i + 1)
                    .append(" nodes ").append(nodes)
                    .append(" nps ").append(nps())
                    .append(" tthit ").append(ttPercent());
            if (Math.abs(s) > MATE_BOUND) {
                int steps = (MATE - Math.abs(s) + 1) / 2;
                sb.append(" score mate ").append(s > 0 ? steps : -steps);
            } else {
                sb.append(" score cp ").append(s);
            }
            sb.append(" pv ").append(rootPv[i]);
            // 主变：第一手之后继续从置换表里顺着走。TT 里可能缺环/走到非法着法，
            // 所以每一步都要在真实棋盘上验一遍，遇到不合法就停——宁可 PV 短，不可 PV 假。
            for (String next : continuation(rootMoves[i], PV_PLIES)) {
                sb.append(' ').append(next);
            }
            sink.onInfo(sb.toString());
        }
    }

    /** 主变最多给多少步（含第一手）。给多了界面放不下，也没人看那么远。 */
    private static final int PV_PLIES = 6;

    /**
     * 第 index 条候选的完整主变（含第一手），UCI 串数组。
     *
     * <p>界面点候选时用它排中文着法；宿主机测试用它验证"PV 里的每一步在真实棋盘上都能走下去"。
     */
    public synchronized String[] principalVariation(int index) {
        if (index < 0 || index >= rootMoves.length) return new String[0];
        String[] tail = continuation(rootMoves[index], PV_PLIES);
        String[] out = new String[tail.length + 1];
        out[0] = packedToUci(rootMoves[index]);
        System.arraycopy(tail, 0, out, 1, tail.length);
        return out;
    }

    /**
     * 从置换表读出 rootMove 之后的主变。
     *
     * @return 后续着法的 UCI 串（不含 rootMove 本身），长度 0..PV_PLIES-1
     */
    String[] continuation(int rootMove, int maxPlies) {
        java.util.List<String> out = new java.util.ArrayList<>();
        Board b = snapshot();
        if (!b.legal(rootMove)) return new String[0];
        b.make(rootMove);
        for (int i = 1; i < maxPlies; i++) {
            long k = keyOf(b.sq, b.redToMove);
            int idx = (int) (k & TT_MASK);
            if (ttKey[idx] != k) break;
            int mv = ttMove[idx];
            if (mv == 0 || !b.legal(mv)) break;
            out.add(packedToUci(mv));
            b.make(mv);
        }
        return out.toArray(new String[0]);
    }

    /** 置换命中率（0..100）。探针为 0 时给 0，不造 100% 的假象。 */
    public int ttPercent() {
        return ttProbes <= 0 ? 0 : (int) (ttHits * 100 / ttProbes);
    }

    private long nps() {
        long el = (System.nanoTime() - startNanos) / 1_000_000L;
        return el <= 0 ? 0 : nodes * 1000L / el;
    }

    private boolean aborted() {
        return stop || Thread.currentThread() != owner;
    }

    private boolean timeUp() {
        return aborted() || System.nanoTime() > deadlineNanos;
    }

    // ------------------------------------------------------------------ 走子

    private void doMake(int packed) {
        int from = packed / 90, to = packed % 90;
        int moving = pos.sq[from];
        int captured = pos.sq[to];
        key ^= ZOB[moving + 7][from];
        if (captured != 0) key ^= ZOB[captured + 7][to];
        key ^= ZOB[moving + 7][to];
        key ^= ZOB_SIDE;
        pos.sq[to] = moving;
        pos.sq[from] = 0;
        pos.redToMove = !pos.redToMove;
    }

    private void doUnmake(int packed, int captured) {
        int from = packed / 90, to = packed % 90;
        int moving = pos.sq[to];
        pos.sq[from] = moving;
        pos.sq[to] = captured;
        pos.redToMove = !pos.redToMove;
        key ^= ZOB_SIDE;
        key ^= ZOB[moving + 7][to];
        if (captured != 0) key ^= ZOB[captured + 7][to];
        key ^= ZOB[moving + 7][from];
    }

    /** 合法根着法（已过滤送将/照面）。 */
    private int[] legalRootMoves() {
        int[] raw = new int[Board.MAX_MOVES];
        int cnt = pos.genMovesInto(pos.redToMove, raw);
        boolean side = pos.redToMove;
        int[] out = new int[cnt];
        int n = 0;
        for (int i = 0; i < cnt; i++) {
            int m = raw[i];
            int cap = pos.sq[m % 90];
            doMake(m);
            boolean ok = !inCheck(side) && !pos.kingsFacing();
            doUnmake(m, cap);
            if (ok) out[n++] = m;
        }
        int[] trimmed = new int[n];
        System.arraycopy(out, 0, trimmed, 0, n);
        return trimmed;
    }

    // ------------------------------------------------------------------ 递归

    private int negamax(int depth, int ply, int alpha, int beta) {
        if ((++nodes & 255) == 0 && timeUp()) stop = true;
        if (aborted()) return 0;

        if (ply > seldepth) seldepth = ply;
        // 重复局面直接判和：否则引擎会无意义地来回挪子（象棋里长捉/长将另算，这里保守按和棋）
        if (ply > 0) {
            for (int h = ply - 2; h >= 0; h -= 2) {
                if (histKeys[h] == key) return 0;
            }
        }

        int alphaOrig = alpha;
        ttProbes++;
        int ttBase = (int) (key & TT_MASK) & ~1;          // 同一组两格
        int ttIdx = ttKey[ttBase] == key ? ttBase
                : (ttKey[ttBase | 1] == key ? (ttBase | 1) : ttBase);
        int ttBestMove = 0;
        if (ttKey[ttIdx] == key) {
            ttHits++;
            ttBestMove = ttMove[ttIdx];
            if (ttDepth[ttIdx] >= depth && depth > 0) {
                int s = probeScore(ttScore[ttIdx], ply);
                byte f = ttFlag[ttIdx];
                if (f == FLAG_EXACT) return s;
                if (f == FLAG_LOWER && s >= beta) return s;
                if (f == FLAG_UPPER && s <= alpha) return s;
            }
        }

        histKeys[ply] = key;
        if (depth <= 0) return quiesce(alpha, beta, 0, ply);

        boolean side = pos.redToMove;
        boolean inCheckNow = inCheck(side);

        // 每层独占一段缓冲，生成后原地排序，整个节点零分配
        int base = slotOf(ply) * SLOT;
        // 将军延伸：被将军时多搜一层，避免在关键节点上看漏杀棋
        if (inCheckNow && ply < MAX_PLY - 6 && depth < MAX_PLY - 2) depth++;
        int cnt = pos.genMovesInto(pos.redToMove, moveBuf, base, base + SLOT);
        for (int i = 0; i < cnt; i++) {
            int m = moveBuf[base + i];
            scoreBuf[base + i] = orderScore(m, pos.sq[m % 90], ply, ttBestMove);
        }
        sortRange(base, cnt);

        int best = -MATE;
        int bestMove = 0;
        boolean any = false;
        for (int i = 0; i < cnt; i++) {
            int m = moveBuf[base + i];
            int cap = pos.sq[m % 90];
            doMake(m);
            if (inCheck(side) || pos.kingsFacing()) {
                doUnmake(m, cap);
                continue;
            }
            any = true;
            // LMR：靠后、安静、非将军局面下先用浅一层试探，超出窗口再补全深度
            int reduce = 0;
            if (depth >= 3 && i >= 3 && cap == 0 && !inCheckNow) {
                reduce = i >= 8 ? 2 : 1;
                if (reduce >= depth) reduce = depth - 2;
                if (reduce < 0) reduce = 0;
            }
            int sc;
            if (i == 0) {
                sc = -negamax(depth - 1, ply + 1, -beta, -alpha);
            } else {
                sc = -negamax(depth - 1 - reduce, ply + 1, -alpha - 1, -alpha);
                if (reduce > 0 && sc > alpha) {
                    sc = -negamax(depth - 1, ply + 1, -alpha - 1, -alpha);
                }
                if (sc > alpha && sc < beta) sc = -negamax(depth - 1, ply + 1, -beta, -alpha);
            }
            doUnmake(m, cap);
            if (aborted()) return 0;
            if (sc > best) {
                best = sc;
                bestMove = m;
            }
            if (sc > alpha) alpha = sc;
            if (alpha >= beta) {
                if (cap == 0) {
                    rememberKiller(ply, m);
                    // history：深度平方加权，避免被浅层噪声淹没
                    if (m >= 0 && m < history.length) {
                        history[m] += depth * depth;
                        if (history[m] > (1 << 20)) {
                            for (int hi = 0; hi < history.length; hi++) history[hi] >>= 1;
                        }
                    }
                }
                break;
            }
        }
        if (!any) return -MATE + ply;   // 将死或困毙

        byte flag = best <= alphaOrig ? FLAG_UPPER : (best >= beta ? FLAG_LOWER : FLAG_EXACT);
        storeTt(ttIdx, depth, best, flag, bestMove, ply);
        return best;
    }

    private int quiesce(int alpha, int beta, int qd, int ply) {
        if ((++nodes & 255) == 0 && timeUp()) stop = true;
        if (aborted()) return 0;

        int stand = evaluate();
        boolean inChk = QUIESCE_CHECK && inCheck(pos.redToMove);   // 第 555 轮实验：被将军时不许站住
        if (qd >= QUIESCE_DEPTH) return stand;
        if (!inChk && stand >= beta) return stand;
        if (!inChk && stand > alpha) alpha = stand;

        boolean side = pos.redToMove;
        int base = slotOf(ply) * SLOT;
        int genCnt = pos.genMovesInto(pos.redToMove, moveBuf, base, base + SLOT);
        int cnt = 0;
        for (int i = 0; i < genCnt; i++) {
            int m = moveBuf[base + i];
            int cap = pos.sq[m % 90];
            if (cap == 0 && !inChk) continue;   // 被将军时连非吃子的解将着也要搜
            moveBuf[base + cnt] = m;
            scoreBuf[base + cnt] = orderScore(m, cap, 0, 0);
            cnt++;
        }
        sortRange(base, cnt);

        int best = stand;
        for (int i = 0; i < cnt; i++) {
            int m = moveBuf[base + i];
            int cap = pos.sq[m % 90];
            // delta 剪枝：就算白吃这一子也追不回差距 → 直接跳过，不用再往下搜
            // （margin 留 200cp，避免"吃子后被反将/反吃"这类战术被误剪）
            if (stand + VAL[Math.abs(cap)] + DELTA_MARGIN <= alpha) continue;
            doMake(m);
            if (inCheck(side) || pos.kingsFacing()) {
                doUnmake(m, cap);
                continue;
            }
            int sc = -quiesce(-beta, -alpha, qd + 1, ply + 1);
            doUnmake(m, cap);
            if (aborted()) return 0;
            if (sc > best) best = sc;
            if (sc > alpha) alpha = sc;
            if (alpha >= beta) break;
        }
        return best;
    }

    // ------------------------------------------------------------------ 置换表

    private int probeScore(int stored, int ply) {
        if (stored > MATE_BOUND) return stored - ply;
        if (stored < -MATE_BOUND) return stored + ply;
        return stored;
    }

    private void storeTt(int idx, int depth, int score, byte flag, int move, int ply) {
        // 简易替换策略：同 key 覆盖；不同 key 时新深度不浅于旧深度才换，避免浅结果冲掉深结果
        // 两格一组：优先放空位/同键/更浅的那一格，深层条目不会被浅层直接挤掉
        int base = idx & ~1;
        int slot = -1;
        for (int k = 0; k < 2; k++) {
            int s = base | k;
            if (ttFlag[s] == 0 || ttKey[s] == key) { slot = s; break; }
        }
        if (slot < 0) {
            slot = ttDepth[base] <= ttDepth[base | 1] ? base : (base | 1);
        }
        idx = slot;
        if (ttFlag[idx] != 0 && ttKey[idx] != key && ttDepth[idx] > depth) return;
        ttKey[idx] = key;
        ttDepth[idx] = (byte) Math.min(127, depth);
        ttScore[idx] = score > MATE_BOUND ? score + ply
                : score < -MATE_BOUND ? score - ply : score;
        ttFlag[idx] = flag;
        if (move != 0) ttMove[idx] = move;
    }

    private void rememberKiller(int ply, int move) {
        if (ply < 0 || ply >= killer.length) return;
        if (killer[ply][0] == move) return;
        killer[ply][1] = killer[ply][0];
        killer[ply][0] = move;
    }

    private int orderScore(int move, int captured, int ply, int ttBestMove) {
        if (move == ttBestMove) return 1_000_000;
        if (captured != 0) {
            int s = 100_000 + Math.abs(captured) * 10;
            if (Math.abs(captured) == Board.K) s += 100_000;
            return s;
        }
        if (ply >= 0 && ply < killer.length) {
            if (killer[ply][0] == move) return 90_000;
            if (killer[ply][1] == move) return 80_000;
        }
        return 1 + Math.min(70_000, history[move]);
    }

    private static int slotOf(int ply) {
        return ply < 0 ? 0 : (ply >= SLOTS ? SLOTS - 1 : ply);
    }

    /** 按上一轮分数把根着法降序排开；首轮全 0，等于保持生成顺序。 */
    private void sortRootByPrev(int[] moves, int[] prevScore) {
        for (int i = 1; i < moves.length; i++) {
            int mv = moves[i];
            int sc = prevScore[mv];
            int j = i - 1;
            while (j >= 0 && prevScore[moves[j]] < sc) {
                moves[j + 1] = moves[j];
                j--;
            }
            moves[j + 1] = mv;
        }
    }

    /** 在 moveBuf/scoreBuf 的一段上按分数降序原地排序。 */
    private void sortRange(int base, int n) {
        for (int i = 1; i < n; i++) {
            int km = moveBuf[base + i], ks = scoreBuf[base + i], j = i - 1;
            while (j >= 0 && scoreBuf[base + j] < ks) {
                moveBuf[base + j + 1] = moveBuf[base + j];
                scoreBuf[base + j + 1] = scoreBuf[base + j];
                j--;
            }
            moveBuf[base + j + 1] = km;
            scoreBuf[base + j + 1] = ks;
        }
    }

    private static void sortDesc(int[] moves, int[] scores, int n) {
        for (int i = 1; i < n; i++) {
            int km = moves[i], ks = scores[i], j = i - 1;
            while (j >= 0 && scores[j] < ks) {
                moves[j + 1] = moves[j];
                scores[j + 1] = scores[j];
                j--;
            }
            moves[j + 1] = km;
            scores[j + 1] = ks;
        }
    }

    // ------------------------------------------------------------------ 将军判定

    private boolean inCheck(boolean red) {
        int k = pos.kingSq(red);
        return k < 0 || attackedBy(k, !red);
    }

    private boolean attackedBy(int target, boolean byRed) {
        int tf = target % 9, tr = target / 9;
        int sign = byRed ? 1 : -1;

        int[][] dirs = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int[] d : dirs) {
            int r = tr, f = tf;
            boolean screen = false;
            while (true) {
                r += d[0];
                f += d[1];
                if (r < 0 || r > 9 || f < 0 || f > 8) break;
                int p = pos.sq[r * 9 + f];
                if (!screen) {
                    if (p != 0) {
                        if (p == sign * Board.R) return true;
                        if (p == sign * Board.K && Math.abs(r - tr) + Math.abs(f - tf) == 1) return true;
                        screen = true;
                    }
                } else if (p != 0) {
                    if (p == sign * Board.C) return true;
                    break;
                }
            }
        }

        int[][] legs = {{-2, -1, -1, 0}, {-2, 1, -1, 0}, {2, -1, 1, 0}, {2, 1, 1, 0},
                        {-1, -2, 0, -1}, {1, -2, 0, -1}, {-1, 2, 0, 1}, {1, 2, 0, 1}};
        for (int[] m : legs) {
            int nr = tr + m[0], nf = tf + m[1];
            int lr = tr + m[2], lf = tf + m[3];
            if (nr < 0 || nr > 9 || nf < 0 || nf > 8) continue;
            if (pos.sq[nr * 9 + nf] != sign * Board.N) continue;
            if (pos.sq[lr * 9 + lf] != 0) continue;
            return true;
        }

        int pawnSign = byRed ? Board.P : -Board.P;
        int forwardFrom = byRed ? tr + 1 : tr - 1;
        if (forwardFrom >= 0 && forwardFrom <= 9 && pos.sq[forwardFrom * 9 + tf] == pawnSign) return true;
        if (tf - 1 >= 0 && pos.sq[tr * 9 + (tf - 1)] == pawnSign) return true;
        if (tf + 1 <= 8 && pos.sq[tr * 9 + (tf + 1)] == pawnSign) return true;
        return false;
    }

    // ------------------------------------------------------------------ 评估

    private static final int[] VAL = {0, 900, 400, 220, 200, 6000, 450, 100};

    /** delta 剪枝余量（cp）：吃子后的静态值仍低于 alpha 这么多就不搜了。 */
    private static final int DELTA_MARGIN = 200;

    /** 静止搜索最大层数（吃到不吃为止的深度上限）。 */
    private static final int QUIESCE_DEPTH = 4;
    /** 实验开关：静止搜索里"被将军必须解将"（第 555 轮，用 bench 双指标判定去留）。 */
    static final boolean QUIESCE_CHECK = false;   // 第 555 轮实测：开=true 会让 MultiPvExactTest/Bench/MidgameBench 全红，默认关闭


    private static final int[] PST_P = {
            0, 0, 0, 0, 0, 0, 0, 0, 0,
            90, 90, 90, 96, 96, 96, 90, 90, 90,
            90, 96, 103, 110, 110, 110, 103, 96, 90,
            86, 90, 96, 103, 110, 103, 96, 90, 86,
            72, 78, 84, 90, 96, 90, 84, 78, 72,
            56, 62, 68, 74, 80, 74, 68, 62, 56,
            42, 46, 50, 54, 58, 54, 50, 46, 42,
            26, 30, 34, 38, 40, 38, 34, 30, 26,
            10, 12, 14, 16, 18, 16, 14, 12, 10,
            0, 0, 0, 0, 0, 0, 0, 0, 0};

    private static final int[] PST_N = {
            0, -4, 0, 0, 0, 0, 0, -4, 0,
            0, 2, 4, 4, 0, 4, 4, 2, 0,
            4, 2, 8, 8, 8, 8, 8, 2, 4,
            2, 6, 8, 6, 10, 6, 8, 6, 2,
            4, 12, 16, 14, 12, 14, 16, 12, 4,
            6, 16, 14, 18, 16, 18, 14, 16, 6,
            8, 16, 16, 18, 18, 18, 16, 16, 8,
            6, 10, 12, 16, 14, 16, 12, 10, 6,
            4, 6, 10, 8, 12, 8, 10, 6, 4,
            0, 2, 4, 4, 4, 4, 4, 2, 0};

    private static final int[] PST_C = {
            6, 4, 0, -10, -12, -10, 0, 4, 6,
            2, 2, 0, -4, -14, -4, 0, 2, 2,
            2, 2, 0, -10, -8, -10, 0, 2, 2,
            0, 0, -2, 4, 10, 4, -2, 0, 0,
            0, 0, 0, 2, 8, 2, 0, 0, 0,
            -2, 0, 4, 2, 6, 2, 4, 0, -2,
            0, 0, 0, 2, 4, 2, 0, 0, 0,
            4, 0, 8, 6, 10, 6, 8, 0, 4,
            0, 2, 4, 6, 6, 6, 4, 2, 0,
            0, 0, 2, 6, 6, 6, 2, 0, 0};

    private static final int[] PST_R = {
            14, 14, 12, 18, 16, 18, 12, 14, 14,
            16, 20, 18, 24, 26, 24, 18, 20, 16,
            12, 12, 12, 18, 18, 18, 12, 12, 12,
            12, 18, 16, 22, 22, 22, 16, 18, 12,
            12, 14, 12, 18, 18, 18, 12, 14, 12,
            12, 16, 14, 20, 20, 20, 14, 16, 12,
            6, 10, 8, 14, 14, 14, 8, 10, 6,
            4, 8, 6, 14, 12, 14, 6, 8, 4,
            8, 4, 8, 16, 8, 16, 8, 4, 8,
            -2, 10, 6, 14, 12, 14, 6, 10, -2};

    /** 静态评估，返回“走子方视角”的分数（centipawn）。 */
    /** 纯子力差（红方视角，cp），不含位置表与仕相加成——给"评估拆解"用。 */
    public int materialDiff() {
        return materialOf(pos.sq);
    }

    /** 静态评估（走子方视角）。 */
    public int evaluate() {
        return evaluateOf(pos.sq, pos.redToMove);
    }

    /** 纯子力差（红方视角）。静态版：不建置换表也能算，UI 里"评估拆解"要用。 */
    public static int materialOf(int[] sq) {
        int score = 0;
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0) continue;
            int ap = Math.abs(p);
            if (ap == Board.K) continue;   // 将帅不算分
            score += p > 0 ? VAL[ap] : -VAL[ap];
        }
        return score;
    }

    /** 静态评估（走子方视角），含子力 + 位置表 + 仕相加成。 */
    public static int evaluateOf(int[] sq, boolean redToMove) {
        int score = 0;
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0) continue;
            int ap = Math.abs(p);
            int idx = p > 0 ? i : 89 - i;
            int ps;
            switch (ap) {
                case Board.P: ps = PST_P[idx]; break;
                case Board.N: ps = PST_N[idx]; break;
                case Board.C: ps = PST_C[idx]; break;
                case Board.R: ps = PST_R[idx]; break;
                default: ps = 0; break;
            }
            score += p > 0 ? (VAL[ap] + ps) : -(VAL[ap] + ps);
        }
        score += guardCountOf(sq, true) * 8 - guardCountOf(sq, false) * 8;
        return redToMove ? score : -score;
    }

    static int guardCountOf(int[] sq, boolean red) {
        int sign = red ? 1 : -1;
        int n = 0;
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == sign * Board.A || p == sign * Board.B) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ 着法编解码

    public static String packedToUci(int packed) {
        return Board.coord(packed / 90) + Board.coord(packed % 90);
    }

    public static int uciToPacked(String s) {
        if (s == null || s.length() < 4) return -1;
        int ff = s.charAt(0) - 'a', fr = s.charAt(1) - '0';
        int tf = s.charAt(2) - 'a', tr = s.charAt(3) - '0';
        if (ff < 0 || ff > 8 || tf < 0 || tf > 8 || fr < 0 || fr > 9 || tr < 0 || tr > 9) return -1;
        return ((9 - fr) * 9 + ff) * 90 + ((9 - tr) * 9 + tf);
    }
}

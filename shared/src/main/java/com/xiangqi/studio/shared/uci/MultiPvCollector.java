package com.xiangqi.studio.shared.uci;

import com.xiangqi.studio.shared.chaos.Candidate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 收集同一轮搜索里每个 multipv 的最新一行。
 *
 * <p>引擎在加深时会重复发 depth N 的各路 PV，而且 <b>某一路 PV 可能比当前最大 depth
 * 慢一层</b>（实测 Pikafish：depth 17 的 PV1/PV2 已到，PV3 还停在 depth 16）。
 * 因此不能“看到 depth 回退就清空”，否则会把正着/第二路全丢掉，只剩第三路。
 *
 * <p>规则：
 * <ul>
 *   <li>每个 multipv 保留最新一行（按 PV 序号覆盖），不因 depth 增大而整体清空；</li>
 *   <li>depth 比当前最大 depth 低 2 层以上，才视为新一次搜索（未 reset 时的兜底）；</li>
 *   <li>收到 bestmove 后置 finished；下一条 info 到达时清空，作为新搜索的起点；</li>
 *   <li>reset() 由平台在每次 go 前调用，最干净。</li>
 * </ul>
 */
public final class MultiPvCollector {

    private final Map<Integer, UciInfo> byPv = new LinkedHashMap<Integer, UciInfo>();
    private int currentDepth;
    private boolean finished;
    private String bestMove;
    private String ponder;

    public synchronized void reset() {
        byPv.clear();
        currentDepth = 0;
        finished = false;
        bestMove = null;
        ponder = null;
    }

    /** @return true 表示本行被纳入候选。 */
    public synchronized boolean accept(String line) {
        if (line == null) {
            return false;
        }
        if (line.startsWith("bestmove")) {
            String[] t = line.trim().split("\\s+");
            bestMove = t.length > 1 && !"(none)".equals(t[1]) ? t[1] : null;
            ponder = null;
            for (int i = 1; i < t.length - 1; i++) {
                if ("ponder".equals(t[i])) {
                    ponder = t[i + 1];
                    break;
                }
            }
            finished = true;
            return false;
        }
        return accept(UciInfo.parse(line));
    }

    /** 已解析的 info（桌面 ThinkData 走这条）。 */
    public synchronized boolean accept(UciInfo info) {
        if (info == null || info.pv().isEmpty() || !info.hasScore()) {
            return false;
        }
        if (finished) {
            // 上一次搜索已结束；这是新搜索的第一行。
            byPv.clear();
            currentDepth = 0;
            finished = false;
        }
        int depth = info.depth();
        if (depth > 0) {
            if (currentDepth > 0 && depth < currentDepth - 1) {
                // 掉两层以上：未 reset 的新搜索。
                byPv.clear();
                currentDepth = depth;
            } else if (depth > currentDepth) {
                currentDepth = depth;
            }
        } else if (currentDepth != 0) {
            // 没有 depth 的 info 只在还没有任何 depth 时收；否则会污染当前轮。
            return false;
        }
        byPv.put(info.multipv(), info);
        return true;
    }

    public synchronized List<Candidate> candidates() {
        List<UciInfo> infos = new ArrayList<UciInfo>(byPv.values());
        Collections.sort(infos, new Comparator<UciInfo>() {
            @Override
            public int compare(UciInfo a, UciInfo b) {
                return Integer.compare(a.multipv(), b.multipv());
            }
        });
        List<Candidate> out = new ArrayList<Candidate>();
        for (UciInfo info : infos) {
            Candidate c = info.toCandidate();
            if (c != null) {
                out.add(c);
            }
        }
        return out;
    }

    public synchronized int depth() {
        return currentDepth;
    }

    public synchronized String bestMove() {
        return bestMove;
    }

    public synchronized String ponder() {
        return ponder;
    }

    public synchronized boolean isEmpty() {
        return byPv.isEmpty();
    }
}

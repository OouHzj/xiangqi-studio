package com.xiangqi.studio.shared.uci;

import com.xiangqi.studio.shared.chaos.Candidate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 一条 UCI {@code info} 行的解析结果。只关心乱走棋需要的字段，其余保留在 raw 里。
 */
public final class UciInfo {

    private final String raw;
    private final int depth;
    private final int seldepth;
    private final int multipv;
    private final int scoreCp;
    private final int mateIn;
    private final boolean hasScore;
    private final boolean mate;
    private final int ttPercent;
    private final long nodes;
    private final long nps;
    private final long timeMs;
    private final List<String> pv;

    private UciInfo(Builder b) {
        this.raw = b.raw;
        this.depth = b.depth;
        this.seldepth = b.seldepth;
        this.multipv = b.multipv < 1 ? 1 : b.multipv;
        this.scoreCp = b.scoreCp;
        this.mateIn = b.mateIn;
        this.hasScore = b.hasScore;
        this.mate = b.mate;
        this.ttPercent = b.ttPercent;
        this.nodes = b.nodes;
        this.nps = b.nps;
        this.timeMs = b.timeMs;
        this.pv = Collections.unmodifiableList(new ArrayList<String>(b.pv));
    }

    /** 平台层已解析好字段时（例如桌面 ThinkData）直接构造，避免回拼 UCI 字符串。 */
    public static UciInfo of(int depth, int multipv, int scoreCp, int mateIn, List<String> pv) {
        Builder b = new Builder("info parsed");
        b.depth = depth;
        b.multipv = multipv;
        b.scoreCp = scoreCp;
        b.mateIn = mateIn;
        b.mate = mateIn != 0;
        b.hasScore = true;
        if (pv != null) {
            b.pv.addAll(pv);
        }
        return new UciInfo(b);
    }

    public static UciInfo parse(String line) {
        if (line == null || !line.startsWith("info")) {
            return null;
        }
        Builder b = new Builder(line);
        String[] t = line.trim().split("\\s+");
        for (int i = 0; i < t.length; i++) {
            String key = t[i];
            if ("depth".equals(key)) {
                b.depth = num(t, i + 1);
            } else if ("seldepth".equals(key)) {
                b.seldepth = num(t, i + 1);
            } else if ("multipv".equals(key)) {
                b.multipv = num(t, i + 1);
            } else if ("tthit".equals(key)) {
                b.ttPercent = num(t, i + 1);
            } else if ("nodes".equals(key)) {
                b.nodes = lnum(t, i + 1);
            } else if ("nps".equals(key)) {
                b.nps = lnum(t, i + 1);
            } else if ("time".equals(key)) {
                b.timeMs = lnum(t, i + 1);
            } else if ("score".equals(key)) {
                String type = at(t, i + 1);
                int v = num(t, i + 2);
                if ("cp".equals(type)) {
                    b.mate = false;
                    b.mateIn = 0;
                    b.scoreCp = v;
                    b.hasScore = true;
                } else if ("mate".equals(type)) {
                    b.mate = true;
                    b.scoreCp = 0;
                    b.mateIn = v;
                    b.hasScore = true;
                } else {
                    try {
                        b.scoreCp = Integer.parseInt(type);
                        b.mateIn = 0;
                        b.mate = false;
                        b.hasScore = true;
                    } catch (NumberFormatException ignored) { }
                }
            } else if ("pv".equals(key)) {
                for (int j = i + 1; j < t.length; j++) {
                    if (!isMoveToken(t[j])) {
                        break;
                    }
                    b.pv.add(t[j]);
                }
                break;
            }
        }
        return new UciInfo(b);
    }

    public String raw() {
        return raw;
    }

    public int depth() {
        return depth;
    }

    public int seldepth() {
        return seldepth;
    }

    public int multipv() {
        return multipv;
    }

    public int scoreCp() {
        return scoreCp;
    }

    public int mateIn() {
        return mateIn;
    }

    public boolean isMate() { return mate; }

    public int ttPercent() { return ttPercent; }

    public boolean hasScore() {
        return hasScore;
    }

    public long nodes() {
        return nodes;
    }

    public long nps() {
        return nps;
    }

    public long timeMs() {
        return timeMs;
    }

    public List<String> pv() {
        return pv;
    }

    /** 有 pv 与分数时转成候选，否则返回 null。 */
    public Candidate toCandidate() {
        if (pv.isEmpty() || !hasScore) {
            return null;
        }
        return Candidate.builder(pv.get(0))
                .scoreCp(scoreCp)
                .mateIn(mateIn)
                .depth(depth)
                .pv(pv)
                .rank(multipv)
                .build();
    }

    public static boolean isMoveToken(String s) {
        if (s == null || s.length() != 4) {
            return false;
        }
        char f0 = s.charAt(0), r0 = s.charAt(1), f1 = s.charAt(2), r1 = s.charAt(3);
        return f0 >= 'a' && f0 <= 'i' && f1 >= 'a' && f1 <= 'i'
                && r0 >= '0' && r0 <= '9' && r1 >= '0' && r1 <= '9';
    }

    private static String at(String[] t, int i) {
        return i >= 0 && i < t.length ? t[i] : "";
    }

    private static int num(String[] t, int i) {
        String s = at(t, i);
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long lnum(String[] t, int i) {
        String s = at(t, i);
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static final class Builder {
        private final String raw;
        private int depth;
        private int seldepth;
        private int multipv = 1;
        private int scoreCp;
        private int mateIn;
        private boolean hasScore;
        private boolean mate;
        private int ttPercent = -1;
        private long nodes;
        private long nps;
        private long timeMs;
        private final List<String> pv = new ArrayList<String>();

        private Builder(String raw) {
            this.raw = raw;
        }
    }
}

package com.xiangqi.studio.shared.chaos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 一条引擎候选着法（MultiPV 的一行）。
 *
 * <p>分数与 mate 都是「走子方视角」：正数对我方有利。{@link #effectiveScore()}
 * 把 mate 折算成可比较的整数，避免 cp 与 mate 混在一起排序。
 *
 * <p>本类保持 Java 8 兼容（安卓 API 24 可直接用），不依赖 Android/JavaFX。
 */
public final class Candidate {

    /** mate 折算基数；必须大于任何正常 cp 分数。 */
    public static final int MATE_BASE = 30000;

    private final String uci;
    private final int scoreCp;
    private final int mateIn;
    private final int depth;
    private final List<String> pv;
    private final int rank;
    private final Set<String> tags;

    private Candidate(Builder b) {
        this.uci = b.uci;
        this.scoreCp = b.scoreCp;
        this.mateIn = b.mateIn;
        this.depth = b.depth;
        this.pv = Collections.unmodifiableList(new ArrayList<String>(b.pv));
        this.rank = b.rank;
        this.tags = Collections.unmodifiableSet(new LinkedHashSet<String>(b.tags));
    }

    public static Builder builder(String uci) {
        return new Builder(uci);
    }

    public String uci() {
        return uci;
    }

    public int scoreCp() {
        return scoreCp;
    }

    /** >0：我方 N 步杀；<0：我方被 N 步杀；0：无 mate。 */
    public int mateIn() {
        return mateIn;
    }

    public int depth() {
        return depth;
    }

    public List<String> pv() {
        return pv;
    }

    /** MultiPV 序号，1 开始。 */
    public int rank() {
        return rank;
    }

    public Set<String> tags() {
        return tags;
    }

    public boolean hasTag(String tag) {
        return tag != null && tags.contains(tag);
    }

    public boolean isMateForUs() {
        return mateIn > 0;
    }

    public boolean isMateAgainstUs() {
        return mateIn < 0;
    }

    /**
     * 可比较分数：mate 优先于普通 cp；我方 mate 越短越高，被 mate 越晚越高。
     */
    public int effectiveScore() {
        if (mateIn > 0) {
            int n = Math.min(mateIn, MATE_BASE - 1);
            return MATE_BASE - n;
        }
        if (mateIn < 0) {
            int n = Math.min(-mateIn, MATE_BASE - 1);
            return -MATE_BASE + n;
        }
        return scoreCp;
    }

    /** 相对最佳着法的损失（cp），不会为负。 */
    public int lossAgainst(Candidate best) {
        if (best == null) {
            return 0;
        }
        int loss = best.effectiveScore() - effectiveScore();
        return loss > 0 ? loss : 0;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(uci).append(" rank=").append(rank)
          .append(" depth=").append(depth);
        if (mateIn != 0) {
            sb.append(" mate=").append(mateIn);
        } else {
            sb.append(" cp=").append(scoreCp);
        }
        if (!tags.isEmpty()) {
            sb.append(" tags=").append(tags);
        }
        return sb.toString();
    }

    public static final class Builder {
        private final String uci;
        private int scoreCp;
        private int mateIn;
        private int depth;
        private List<String> pv = new ArrayList<String>();
        private int rank = 1;
        private Set<String> tags = new LinkedHashSet<String>();

        private Builder(String uci) {
            if (uci == null || uci.length() != 4) {
                throw new IllegalArgumentException("uci move must be 4 chars: " + uci);
            }
            this.uci = uci;
        }

        public Builder scoreCp(int scoreCp) {
            this.scoreCp = scoreCp;
            return this;
        }

        public Builder mateIn(int mateIn) {
            this.mateIn = mateIn;
            return this;
        }

        public Builder depth(int depth) {
            this.depth = depth;
            return this;
        }

        public Builder pv(List<String> pv) {
            this.pv = pv == null ? new ArrayList<String>() : new ArrayList<String>(pv);
            return this;
        }

        public Builder rank(int rank) {
            this.rank = rank < 1 ? 1 : rank;
            return this;
        }

        public Builder tag(String tag) {
            if (tag != null && !tag.isEmpty()) {
                this.tags.add(tag);
            }
            return this;
        }

        public Builder tags(Set<String> tags) {
            this.tags = tags == null ? new LinkedHashSet<String>() : new LinkedHashSet<String>(tags);
            return this;
        }

        public Candidate build() {
            return new Candidate(this);
        }
    }
}

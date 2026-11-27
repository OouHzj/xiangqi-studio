package com.xiangqi.studio.shared.chaos;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 一次选择所需的局面上下文。平台层负责填：当前评估、回合数、会导致三次重复的着法、残局标志、局面 key。
 */
public final class ChaosContext {

    private final int evalCp;
    private final int ply;
    private final Set<String> repetitionMoves;
    private final Set<String> legalMoves;
    private final boolean endgame;
    private final long positionKey;

    private ChaosContext(Builder b) {
        this.evalCp = b.evalCp;
        this.ply = b.ply;
        this.repetitionMoves = Collections.unmodifiableSet(new LinkedHashSet<String>(b.repetitionMoves));
        this.legalMoves = Collections.unmodifiableSet(new LinkedHashSet<String>(b.legalMoves));
        this.endgame = b.endgame;
        this.positionKey = b.positionKey;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static ChaosContext of(int evalCp, int ply) {
        return builder().evalCp(evalCp).ply(ply).build();
    }

    public int evalCp() {
        return evalCp;
    }

    public int ply() {
        return ply;
    }

    public Set<String> repetitionMoves() {
        return repetitionMoves;
    }

    /** 当前局面合法着法（UCI）。为空表示不启用过滤。 */
    public Set<String> legalMoves() {
        return legalMoves;
    }

    public boolean endgame() {
        return endgame;
    }

    public long positionKey() {
        return positionKey;
    }

    public static final class Builder {
        private int evalCp;
        private int ply;
        private Set<String> repetitionMoves = new LinkedHashSet<String>();
        private Set<String> legalMoves = new LinkedHashSet<String>();
        private boolean endgame;
        private long positionKey;

        public Builder evalCp(int evalCp) {
            this.evalCp = evalCp;
            return this;
        }

        public Builder ply(int ply) {
            this.ply = ply < 0 ? 0 : ply;
            return this;
        }

        public Builder repetitionMoves(Set<String> moves) {
            this.repetitionMoves = moves == null
                    ? new LinkedHashSet<String>() : new LinkedHashSet<String>(moves);
            return this;
        }

        public Builder legalMoves(Set<String> moves) {
            this.legalMoves = moves == null
                    ? new LinkedHashSet<String>() : new LinkedHashSet<String>(moves);
            return this;
        }

        public Builder endgame(boolean endgame) {
            this.endgame = endgame;
            return this;
        }

        public Builder positionKey(long positionKey) {
            this.positionKey = positionKey;
            return this;
        }

        public ChaosContext build() {
            return new ChaosContext(this);
        }
    }
}

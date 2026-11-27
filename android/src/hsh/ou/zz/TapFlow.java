package hsh.ou.zz;

/**
 * 「点两下走一步」的判定（纯逻辑，宿主机可测）。
 *
 * <p>以前这段逻辑散在 `MainActivity.onPoint()` 与 `GameView.select()` 里：
 * 有选中且目标是合法落点就走、否则改选中。散着的坏处是改一处忘一处——
 * 比如"点到空格"到底是取消选中还是把空格外选中，两处理解不一致就会出现怪行为。
 */
public final class TapFlow {

    /** 一次点击应该做什么。 */
    public enum Action {
        /** 选中/切换选中这一格。 */
        SELECT,
        /** 从 from 走到 to。 */
        MOVE,
        /** 取消选中。 */
        CLEAR
    }

    /** 判定结果：action + 涉及的两格（不需要时填 -1）。 */
    public static final class Step {
        public final Action action;
        public final int from;
        public final int to;

        Step(Action action, int from, int to) {
            this.action = action;
            this.from = from;
            this.to = to;
        }

        @Override
        public String toString() {
            return action + "(" + from + "→" + to + ")";
        }
    }

    private TapFlow() {
    }

    /**
     * @param selected   当前选中格（-1 表示没选中）
     * @param tapped     这次点到的格
     * @param board      当前局面（用来判合法着法与"这一格有没有自己的子"）
     */
    public static Step decide(int selected, int tapped, Board board) {
        if (board == null || tapped < 0 || tapped > 89) {
            return new Step(Action.CLEAR, -1, -1);
        }
        if (selected == tapped) {
            return new Step(Action.CLEAR, -1, -1);
        }
        if (selected >= 0 && selected <= 89 && board.legal(selected * 90 + tapped)) {
            return new Step(Action.MOVE, selected, tapped);
        }
        // 空格且不是合法落点：取消选中（比"把空格外选中"更符合直觉）
        if (board.sq[tapped] == 0) {
            return new Step(Action.CLEAR, -1, -1);
        }
        return new Step(Action.SELECT, tapped, -1);
    }
}

package com.sojourners.chess.openbook;

import com.sojourners.chess.domain.openbook.MoveRule;
import com.sojourners.chess.model.BookData;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public interface OpenBook {

    List<BookData> get(char[][] board, boolean redGo);

    List<BookData> get(String fenCode, boolean onlyFinalPhase);

    void close();

    default List<BookData> query(char[][] board, boolean redGo, MoveRule mr) {
        List<BookData> list = get(board, redGo);
        sort(list, mr);
        return list;
    }

    default List<BookData> query(String fenCode, boolean onlyFinalPhase, MoveRule mr) {
        List<BookData> list = get(fenCode, onlyFinalPhase);
        sort(list, mr);
        return list;
    }

    /**
     * 三份逐字相同的胜率算法收一处（Bh/Pf/Xqb 原本各抄了一份）。
     *
     * <p>先转 {@code int} 再除 100 这个顺序是原有语义：结果被截断到两位小数，
     * 不是四舍五入。三项全 0 时分母为 0，{@code (int) NaN} 得 0——同样照旧。
     */
    static double winRate(int win, int draw, int lost) {
        return (int) (10000 * (win + draw / 2.0d) / (win + draw + lost)) / 100d;
    }

    default void sort(List<BookData> list, MoveRule rule) {
        switch (rule) {
            case FULL_RANDOM -> Collections.shuffle(list);
            case BEST_WINRATE -> list.sort(Comparator.comparingDouble(BookData::getWinRate).reversed());
            case BEST_SCORE, POSITIVE_RANDOM -> {
                list.sort(Comparator.comparingInt(BookData::getScore).reversed());
                if (rule == MoveRule.POSITIVE_RANDOM) {
                    int positives = 0;
                    while (positives < list.size() && list.get(positives).getScore() > 0) positives++;
                    Collections.shuffle(list.subList(0, positives));
                }
            }
        }
    }
}

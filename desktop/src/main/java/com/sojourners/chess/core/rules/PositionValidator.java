package com.sojourners.chess.core.rules;

import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Square;

import java.util.HashMap;
import java.util.Map;

/**
 * 盘面合法性校验，逐行搬自 {@code XiangqiUtils.validateChessBoard:646-690}。
 * 判定阈值与计数上限一律照抄，未做任何"修正"。
 *
 * <p>注意它只校验 将/象/士 的落点、各类棋子数量、以及双方恰好各有一将；
 * 兵是否过河、炮车位置等一概不管。旧代码用它在导入棋谱后弹"局面不合法"
 * 确认框（Controller:724、EditChessBoardController:150、AbstractGraphLinker:503），
 * 那个提示的措辞与出现条件都依赖这里的宽松程度。
 */
public final class PositionValidator {

    private PositionValidator() {
    }

    public static boolean isLegal(Position p) {
        Map<Character, Integer> counts = new HashMap<>(32);
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 9; col++) {
                char g = p.at(Square.ofRowCol(row, col));
                if ((g == 'k' || g == 'K') && ((row > 2 && row < 7) || col < 3 || col > 5)) {
                    return false;
                }
                if ((g == 'b' || g == 'B')
                        && ((row != 0 && row != 2 && row != 4 && row != 5 && row != 7 && row != 9)
                        || (col != 0 && col != 2 && col != 4 && col != 6 && col != 8))) {
                    return false;
                }
                if ((g == 'a' || g == 'A')
                        && ((row > 2 && row < 7) || col < 3 || col > 5
                        || (row <= 2 && (row + col) % 2 == 0)
                        || (row >= 7 && (row + col) % 2 == 1))) {
                    return false;
                }
                if (g != Position.EMPTY_SQUARE) {
                    counts.merge(g, 1, Integer::sum);
                }
            }
        }

        for (Map.Entry<Character, Integer> entry : counts.entrySet()) {
            char key = entry.getKey();
            int value = entry.getValue();
            if (key == 'r' || key == 'R' || key == 'b' || key == 'B' || key == 'a'
                    || key == 'A' || key == 'c' || key == 'C' || key == 'n' || key == 'N') {
                if (value > 2) {
                    return false;
                }
            }
            if (key == 'p' || key == 'P') {
                if (value > 5) {
                    return false;
                }
            }
        }

        return counts.get('k') != null && counts.get('k') == 1
                && counts.get('K') != null && counts.get('K') == 1;
    }
}

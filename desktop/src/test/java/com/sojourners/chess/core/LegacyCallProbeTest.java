package com.sojourners.chess.core;

import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.util.XiangqiUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 证明"不初始化 JavaFX toolkit 就能调用 ChessBoard 与 XiangqiUtils 的静态方法"。
 * 这是 core 层测试能跑在普通 mvn test 里的前提。
 *
 * <p>本测试变红意味着有人给这些类加了需要 FX 的静态初始化，core 的整套测试
 * 骨架随之失效 —— 那时必须停下来处理，不要给测试加 toolkit 启动来绕过。
 *
 * <p>旧规则方法（canGo/isJiang/isSha/jieJiang/validateChessBoard）与 ZobristUtils
 * 已随阶段 1 删除，因此这里只保留仍然存在的入口。期望值取自删除前实测。
 */
class LegacyCallProbeTest {

    private static final String INITIAL_WITH_SIDES =
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w";

    @Test
    void fenStaticsAreCallableHeadless() {
        char[][] b = XiangqiUtils.fenToBoard(INITIAL_WITH_SIDES);
        assertEquals(10, b.length);
        assertEquals(9, b[0].length);
        assertEquals('r', b[0][0]);
        assertEquals('K', b[9][4]);
        assertEquals(INITIAL_WITH_SIDES.split(" ")[0] + " w - - 0 1", ChessBoard.fenCode(b, true));
        assertFalse(XiangqiUtils.isReverse(INITIAL_WITH_SIDES));
    }

    @Test
    void chessBoardStaticsAreCallableWithoutFxToolkit() {
        // 触发 ChessBoard 类初始化，含 :40-45 那个读 sound/*.wav 构造 SoundPlayer 的 static 块
        assertEquals("e0e1", ChessBoard.stepForEngine(4, 9, 4, 8));
    }
}

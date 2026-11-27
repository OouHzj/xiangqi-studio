package com.sojourners.chess.persistence;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FqnMapTest {

    private static final FqnMap SAMPLE = new FqnMap(Map.of(
            "com.sojourners.chess.openbook.MoveRule",
            "com.sojourners.chess.domain.openbook.MoveRule"));

    @Test
    void plainClassNameIsMapped() {
        assertEquals("com.sojourners.chess.domain.openbook.MoveRule",
                SAMPLE.map("com.sojourners.chess.openbook.MoveRule"));
    }

    @Test
    void unknownNamePassesThroughUntouched() {
        assertEquals("java.util.Date", SAMPLE.map("java.util.Date"));
        assertEquals("com.sojourners.chess.config.Properties",
                SAMPLE.map("com.sojourners.chess.config.Properties"));
    }

    @Test
    void emptyMapTouchesNothing() {
        assertEquals("com.sojourners.chess.openbook.MoveRule",
                FqnMap.IDENTITY.map("com.sojourners.chess.openbook.MoveRule"));
        assertEquals("[Lcom.sojourners.chess.openbook.MoveRule;",
                FqnMap.IDENTITY.map("[Lcom.sojourners.chess.openbook.MoveRule;"));
    }

    /** 数组要保住前后缀，只换中间的元素名。这条最容易漏。 */
    @Test
    void referenceArrayKeepsItsWrappers() {
        assertEquals("[Lcom.sojourners.chess.domain.openbook.MoveRule;",
                SAMPLE.map("[Lcom.sojourners.chess.openbook.MoveRule;"));
        assertEquals("[[Lcom.sojourners.chess.domain.openbook.MoveRule;",
                SAMPLE.map("[[Lcom.sojourners.chess.openbook.MoveRule;"));
    }

    /** 斜杠形态也认。序列化流里字段描述符用的就是斜杠。 */
    @Test
    void slashFormIsAlsoRecognised() {
        assertEquals("[Lcom.sojourners.chess.domain.openbook.MoveRule;",
                SAMPLE.map("[Lcom/sojourners/chess/openbook/MoveRule;"));
    }

    @Test
    void primitiveArraysHaveNothingToMap() {
        assertEquals("[I", SAMPLE.map("[I"));
        assertEquals("[[B", SAMPLE.map("[[B"));
    }

    @Test
    void nullIsNotNullPointerHere() {
        assertNull(SAMPLE.map(null));
    }
}

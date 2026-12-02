package com.sojourners.chess.openbook;

import com.sojourners.chess.core.codec.FenCodec;
import com.sojourners.chess.core.legacy.LegacyBoard;
import com.sojourners.chess.core.model.Move;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BundledRepertoireTest {
    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void shippedAssetsProvideRootAndDeepSuggestions() {
        var root = FenCodec.parse(FenCodec.INITIAL_FEN);
        var first = BundledRepertoire.instance().get(LegacyBoard.toCells(root), true);
        assertTrue(first.size() >= 10);
        assertTrue(first.stream().anyMatch(row -> row.getMove().equals("h2e2")));

        var position = root;
        for (String move : "h2e2,h9g7,h0g2,i9h9,i0h0,h7h3,g3g4,h3g3,h0h9,g7h9,e2e6,b7d7,b2b4".split(","))
            position = position.play(Move.ofIccs(move));
        var deep = BundledRepertoire.instance().get(LegacyBoard.toCells(position), false);
        assertTrue(deep.size() >= 3, deep.toString());
        assertTrue(deep.stream().allMatch(row -> "内置开局库".equals(row.getSource())));
    }
}

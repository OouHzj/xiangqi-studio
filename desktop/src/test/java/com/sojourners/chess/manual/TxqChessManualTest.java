package com.sojourners.chess.manual;

import com.sojourners.chess.model.ManualRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class TxqChessManualTest {
    @Test
    void roundTripsTwoBranchesThroughProductionReader(@TempDir Path dir) {
        var head = new ManualRecord(0, "", "");
        head.getList().add(new ManualRecord(1, "h2e2", "炮二平五"));
        head.getList().add(new ManualRecord(2, "b2e2", "炮八平五"));
        var original = new ChessManual();
        original.setName("主变与分支");
        original.setHead(head);
        var file = dir.resolve("branch.txq").toFile();

        var store = new TxqChessManualImpl();
        store.saveChessManual(original, file);
        var loaded = store.openChessManual(file);

        assertNotNull(loaded);
        assertEquals(original.getName(), loaded.getName());
        assertEquals(2, loaded.getHead().getList().size());
        assertEquals("h2e2", loaded.getHead().getList().get(0).getMove());
        assertEquals("炮八平五", loaded.getHead().getList().get(1).getCnMove());
    }
}

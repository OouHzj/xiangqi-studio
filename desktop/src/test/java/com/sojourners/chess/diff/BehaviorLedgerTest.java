package com.sojourners.chess.diff;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 台账格式若被改坏，差分门禁会【静默】失效 —— 所以格式本身必须有测试。
 */
class BehaviorLedgerTest {

    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void parsesTheRealLedger() throws IOException {
        Map<String, BehaviorLedger.Entry> entries = BehaviorLedger.load(realLedger());
        assertFalse(entries.isEmpty(), "台账一条都没解析出来，多半是表格格式坏了");
        for (BehaviorLedger.Entry e : entries.values()) {
            assertTrue(BehaviorLedger.STATUSES.contains(e.status()),
                    e.id() + " 的 status 非法: " + e.status());
            assertFalse(e.phenomenon().isBlank(), e.id() + " 缺现象");
            assertFalse(e.rootCause().isBlank(), e.id() + " 缺根因");
            assertFalse(e.impact().isBlank(), e.id() + " 缺影响面");
            assertFalse(e.date().isBlank(), e.id() + " 缺日期");
        }
    }

    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void knownApprovedEntriesAreVisibleToTheGate() throws IOException {
        Map<String, BehaviorLedger.Entry> entries = BehaviorLedger.load(realLedger());
        assertTrue(BehaviorLedger.approved(entries, "BC-1"), "BC-1 应为 APPROVED");
        assertTrue(BehaviorLedger.approved(entries, "BC-6"), "BC-6 应为 APPROVED");
        assertFalse(BehaviorLedger.approved(entries, "BC-404"), "不存在的 id 不能算批准");
    }

    @Test
    void skipsHeaderAndSeparatorRows() throws IOException {
        Path tmp = Files.createTempFile("ledger", ".md");
        Files.writeString(tmp, """
                散文里也有 | 号不该被读：|不该出现|
                | id | 现象 | 根因 | 影响面 | status | 日期 |
                |---|---|---|---|---|---|
                | BC-99 | x | y | z | APPROVED | 2026-09-18 |
                | BC-98 | a | b | c | PENDING | 2026-09-18 |
                """, StandardCharsets.UTF_8);
        Map<String, BehaviorLedger.Entry> entries = BehaviorLedger.load(tmp);
        assertEquals(2, entries.size(), entries.keySet().toString());
        assertTrue(BehaviorLedger.approved(entries, "BC-99"));
        assertFalse(BehaviorLedger.approved(entries, "BC-98"));
    }

    private static Path realLedger() {
        Path p = Path.of("docs/refactor/behavior-changes.md");
        assertTrue(Files.exists(p), "台账不存在，差分门禁将无条件失败: " + p.toAbsolutePath());
        return p;
    }
}

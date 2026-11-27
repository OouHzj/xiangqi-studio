package com.sojourners.chess.lan;

import com.xiangqi.studio.shared.net.LanProtocol;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 线协议回归：请求/响应都能被自己的解析器读回，异常输入给出可读错误。 */
class LanProtocolTest {

    @Test
    void requestRoundTrip() {
        String line = LanProtocol.request("123456",
                "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1", 18, 0);
        LanProtocol.Req req = LanProtocol.parseRequest(line);
        assertEquals("123456", req.token);
        assertTrue(req.fen.startsWith("rnbakabnr/9/1c5c1"));
        assertEquals(18, req.depth);
        assertEquals(0, req.movetime);
    }

    @Test
    void movetimeRequest() {
        LanProtocol.Req req = LanProtocol.parseRequest(
                LanProtocol.request("9", "4k4/9/9/9/9/9/9/9/9/4K4 w - - 0 1", 99, 1500));
        assertEquals(1500, req.movetime);
    }

    @Test
    void responseCarriesResult() {
        String line = LanProtocol.response(new LanProtocol.Result(
                "h2e2", 21, -35, null, Arrays.asList("h2e2", "h9g7", "h0g2")));
        assertEquals("h2e2", LanProtocol.text(line, "bestmove"));
        assertEquals(21, LanProtocol.integer(line, "depth", 0));
        assertEquals(-35, LanProtocol.integer(line, "score", 0));
        assertTrue(line.contains("\"pv\":[\"h2e2\",\"h9g7\",\"h0g2\"]"));
        assertTrue(line.contains("\"ok\":true"));
    }

    @Test
    void quotesAreEscaped() {
        String line = LanProtocol.request("a\"b\\c", "fen", 1, 0);
        LanProtocol.Req req = LanProtocol.parseRequest(line);
        assertEquals("a\"b\\c", req.token);
    }

    @Test
    void missingFenRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> LanProtocol.parseRequest("{\"token\":\"1\",\"depth\":10}"));
        assertThrows(IllegalArgumentException.class, () -> LanProtocol.parseRequest(null));
    }

    @Test
    void missingKeysFallBack() {
        LanProtocol.Req req = LanProtocol.parseRequest("{\"fen\":\"4k4/9/9/9/9/9/9/9/9/4K4 w - - 0 1\"}");
        assertEquals("", req.token);
        assertEquals(18, req.depth);
        assertEquals(0, req.movetime);
        assertNull(LanProtocol.text(req.fen, "nope"));
    }

    @Test
    void errorShape() {
        String line = LanProtocol.error("bad token");
        assertTrue(line.contains("\"ok\":false"));
        assertEquals("bad token", LanProtocol.text(line, "error"));
    }
}

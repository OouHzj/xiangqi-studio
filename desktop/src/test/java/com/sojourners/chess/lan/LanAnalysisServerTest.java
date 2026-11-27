package com.sojourners.chess.lan;

import com.xiangqi.studio.shared.net.LanProtocol;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 服务端回归：真实 socket、一次一请求、口令校验、异常可读。 */
class LanAnalysisServerTest {

    private static final String FEN = "4k4/9/9/9/9/9/9/9/9/4K4 w - - 0 1";

    private static String call(LanAnalysisServer server, String request) throws Exception {
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.setSoTimeout(5000);
            Writer w = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
            w.write(request);
            w.write("\n");
            w.flush();
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            return r.readLine();
        }
    }

    @Test
    void servesOneRequest() throws Exception {
        LanAnalysisServer server = new LanAnalysisServer(0, "123456", req -> {
            assertEquals(12, req.depth);
            assertEquals("123456", req.token);
            return new LanProtocol.Result("h2e2", 20, 15, null,
                    Arrays.asList("h2e2", "h9g7"));
        });
        server.start();
        try {
            String line = call(server, LanProtocol.request("123456", FEN, 12, 0));
            assertEquals("h2e2", LanProtocol.text(line, "bestmove"));
            assertEquals(20, LanProtocol.integer(line, "depth", 0));
            assertEquals(15, LanProtocol.integer(line, "score", 0));
            assertTrue(line.contains("h9g7"));
        } finally {
            server.close();
        }
    }

    @Test
    void rejectsBadToken() throws Exception {
        LanAnalysisServer server = new LanAnalysisServer(0, "123456",
                req -> new LanProtocol.Result("h2e2", 20, 0, null, null));
        server.start();
        try {
            String line = call(server, LanProtocol.request("000000", FEN, 12, 0));
            assertTrue(line.contains("\"ok\":false"));
            assertEquals("bad token", LanProtocol.text(line, "error"));
        } finally {
            server.close();
        }
    }

    @Test
    void reportsAnalyzerFailure() throws Exception {
        LanAnalysisServer server = new LanAnalysisServer(0, "1", req -> {
            throw new IllegalStateException("engine busy");
        });
        server.start();
        try {
            String line = call(server, LanProtocol.request("1", FEN, 12, 0));
            assertTrue(line.contains("\"ok\":false"));
            assertEquals("analyze failed", LanProtocol.text(line, "error"));
            assertFalse(server.lastClient().isEmpty());
        } finally {
            server.close();
        }
    }

    @Test
    void rejectsMalformedRequest() throws Exception {
        LanAnalysisServer server = new LanAnalysisServer(0, "1",
                req -> new LanProtocol.Result("h2e2", 20, 0, null, null));
        server.start();
        try {
            String line = call(server, "not-json");
            assertTrue(line.contains("bad request"));
        } finally {
            server.close();
        }
    }
}

package com.sojourners.chess.lan;

import com.xiangqi.studio.shared.net.LanProtocol;

import com.sojourners.chess.core.codec.FenCodec;
import com.sojourners.chess.core.model.Move;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.rules.Rules;
import com.sojourners.chess.domain.engine.EngineConfig;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 端到端：真实 Pikafish + 真实 socket。引擎/ NNUE 不在本机时自动跳过，
 * 保证 CI 或没装引擎的机器不会红。
 */
class LanEngineIntegrationTest {

    private static final String START = "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1";

    @Test
    void analyzesStartPositionOverTcp() throws Exception {
        Path exe = Path.of(System.getProperty("tchess.engine",
                "E:/tchess_V1.9/皮卡鱼 20260131/pikafish-avx2.exe"));
        Path nnue = Path.of(System.getProperty("tchess.nnue",
                "E:/deepseek/pikafish-test/pikafish.nnue"));
        assumeTrue(Files.isRegularFile(exe), "缺少引擎: " + exe);
        assumeTrue(Files.isRegularFile(nnue), "缺少 NNUE: " + nnue);

        LinkedHashMap<String, String> options = new LinkedHashMap<String, String>();
        options.put("Threads", "1");
        options.put("Hash", "64");
        options.put("MultiPV", "1");
        options.put("EvalFile", nnue.toString());
        EngineConfig ec = new EngineConfig("pikafish", exe.toString(), "uci", options);

        UciEngineAnalyzer analyzer = new UciEngineAnalyzer(ec);
        LanAnalysisServer server = new LanAnalysisServer(0, "123456", analyzer);
        server.start();
        try {
            String line;
            try (Socket s = new Socket("127.0.0.1", server.port())) {
                s.setSoTimeout(60000);
                Writer w = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
                w.write(LanProtocol.request("123456", START, 6, 0));
                w.write("\n");
                w.flush();
                BufferedReader r = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                line = r.readLine();
            }
            assertTrue(line != null && line.contains("\"ok\":true"), "响应: " + line);
            String best = LanProtocol.text(line, "bestmove");
            assertTrue(best != null && best.matches("[a-i][0-9][a-i][0-9]"), "bestmove: " + best);

            Position p = FenCodec.parse(START);
            List<String> legal = new ArrayList<String>();
            for (Move m : Rules.legalMoves(p)) legal.add(m.iccs());
            assertTrue(legal.contains(best), "引擎着法不在合法集里: " + best);
            assertTrue(LanProtocol.integer(line, "depth", 0) >= 1, "depth 应 >= 1");
        } finally {
            server.close();
            analyzer.close();
        }
    }
}

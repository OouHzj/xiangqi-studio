package hsh.ou.zz;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class EngineLifecycleTest {
    private static final String ROOT = new Board().fen();
    private static final String NEXT = "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C2C4/9/RNBAKABNR b - - 0 1";

    public static void main(String[] args) throws Exception {
        drainsOldOutputBeforeNextPosition();
        fallsBackAfterReadyEngineExits();
        recoversWhenStopHasNoReply();
        System.out.println("ENGINE_LIFECYCLE_OK");
    }

    private static void drainsOldOutputBeforeNextPosition() {
        Engine engine = new Engine(new File("."));
        Captured caught = new Captured();
        engine.listener = caught;
        FakeProcess process = new FakeProcess("");
        try {
            check("attach", engine.attachNative(process));
            engine.handleNativeLine(process, "readyok");
            engine.analyzeLimit(ROOT, 500, 4);
            engine.analyzeLimit(NEXT, 500, 4);
            check("stop-sent", process.commands().contains("stop\n"));
            check("waits-before-new-position", !process.commands().contains(NEXT));
            engine.handleNativeLine(process, "info depth 8 score cp 24 pv b2e2");
            check("obsolete-info-dropped", caught.moves.isEmpty());
            engine.handleNativeLine(process, "bestmove b2e2");
            check("obsolete-best-dropped", caught.best.isEmpty());
            check("starts-next-after-answer", process.commands().contains("position fen " + NEXT));
            engine.handleNativeLine(process, "info depth 4 score cp 60 pv h9g7");
            engine.handleNativeLine(process, "bestmove h9g7");
            check("new-search-publishes", caught.moves.equals(List.of("h9g7")) && caught.best.equals(List.of("h9g7")));
        } finally {
            engine.quit();
        }
        FakeProcess late = new FakeProcess("");
        check("late-spawn-closed", !engine.attachNative(late) && late.closed && !engine.isReady());
    }

    private static void fallsBackAfterReadyEngineExits() {
        Engine engine = new Engine(new File("."));
        Captured caught = new Captured();
        engine.listener = caught;
        FakeProcess process = new FakeProcess("readyok\n");
        try {
            engine.attachNative(process);
            engine.readLoop(process);
            check("eof-after-ready-falls-back", engine.isJavaMode() && engine.isReady() && process.closed);
            int readyEvents = caught.ready;
            engine.handleNativeLine(process, "readyok");
            engine.handleJavaLine(new JavaUci(engine), "readyok");
            check("obsolete-transport-dropped", readyEvents == 2 && caught.ready == readyEvents);
        } finally {
            engine.quit();
        }
    }

    private static void recoversWhenStopHasNoReply() throws InterruptedException {
        Engine engine = new Engine(new File("."));
        Captured caught = new Captured();
        engine.listener = caught;
        FakeProcess process = new FakeProcess("");
        try {
            engine.attachNative(process);
            engine.handleNativeLine(process, "readyok");
            engine.analyzeLimit(ROOT, 500, 4);
            engine.analyzeLimit(NEXT, 250, 2);
            check("stop-timeout-restarts", caught.done.await(9, TimeUnit.SECONDS)
                    && engine.isJavaMode() && process.closed);
            Board next = new Board();
            check("valid-next-position", next.fromFen(NEXT));
            check("queued-position-searched", next.legal(Notation.uciToPacked(caught.best.get(0))));
        } finally {
            engine.quit();
        }
    }

    private static void check(String name, boolean ok) {
        if (!ok) throw new AssertionError(name);
        System.out.println("PASS " + name);
    }

    private static final class Captured implements Engine.Listener {
        final List<String> moves = new ArrayList<>();
        final List<String> best = new ArrayList<>();
        final CountDownLatch done = new CountDownLatch(1);
        int ready;

        @Override public void onInfo(Engine.Line info) { moves.add(info.pv.get(0)); }
        @Override public void onBestMove(String move, String ponder) { best.add(move); done.countDown(); }
        @Override public void onReady() { ready++; }
        @Override public void onError(String message) {}
    }

    private static final class FakeProcess extends Process {
        final ByteArrayOutputStream sent = new ByteArrayOutputStream();
        final ByteArrayInputStream received;
        boolean closed;

        FakeProcess(String script) {
            received = new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8));
        }
        String commands() { return sent.toString(StandardCharsets.UTF_8); }
        @Override public OutputStream getOutputStream() { return sent; }
        @Override public InputStream getInputStream() { return received; }
        @Override public InputStream getErrorStream() { return new ByteArrayInputStream(new byte[0]); }
        @Override public int waitFor() { return 0; }
        @Override public int exitValue() { return 0; }
        @Override public void destroy() { closed = true; }
    }
}

package hsh.ou.zz;

/**
 * 内置纯 Java 引擎的 UCI 适配层。
 *
 * <p>为什么需要它：皮卡鱼是 arm64 静态可执行文件，从 nativeLibraryDir 直接 exec。
 * 在 x86_64 模拟器上 houdini64 跑不动它（执行即 SIGSEGV），UCI 子进程立刻 EOF，
 * 界面会永远停在“等待引擎输出”。这一层用同样的 UCI 文本协议顶上去，
 * 上层 {@link Engine}、MainActivity、乱走棋逻辑完全不用改。
 *
 * <p>真正的搜索在 {@link XqSearch} 里（纯 Java、可在宿主机单测）。
 */
final class JavaUci implements XqSearch.Sink {

    private final Engine engine;
    private final XqSearch search;

    JavaUci(Engine engine) {
        this.engine = engine;
        this.search = new XqSearch(this);
    }

    // ------------------------------------------------------------------ UCI 命令

    void onCommand(String cmd) {
        if (cmd == null) return;
        if (cmd.startsWith("position")) {
            parsePosition(cmd);
        } else if (cmd.startsWith("setoption")) {
            if (cmd.contains("MultiPV")) {
                try { search.setMultiPv(Integer.parseInt(lastWord(cmd))); } catch (Exception ignored) { }
            }
        } else if (cmd.startsWith("go")) {
            startGo(cmd);
        } else if (cmd.equals("stop") || cmd.equals("quit")) {
            search.stop();
        } else if (cmd.equals("isready")) {
            engine.handleJavaLine(this, "readyok");
        } else if (cmd.equals("uci")) {
            engine.handleJavaLine(this, "uciok");
        }
    }

    private static String lastWord(String s) {
        String[] t = s.trim().split("\\s+");
        return t.length == 0 ? "" : t[t.length - 1];
    }

    private void parsePosition(String cmd) {
        // 解析规则在 PositionCmd（纯逻辑、宿主机可测），这里只负责把结果交给搜索
        Board b = PositionCmd.parse(cmd);
        if (b == null) return;
        search.setBoard(b);
    }

    private void startGo(String cmd) {
        int depth = 0;
        long movetime = 0;
        String[] t = cmd.split("\\s+");
        for (int i = 0; i < t.length; i++) {
            if ("depth".equals(t[i]) && i + 1 < t.length) depth = safeInt(t[i + 1]);
            else if ("movetime".equals(t[i]) && i + 1 < t.length) movetime = safeInt(t[i + 1]);
            else if ("infinite".equals(t[i])) movetime = 60000L;
        }
        search.go(depth, movetime);
    }

    private static int safeInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }

    // ------------------------------------------------------------------ Sink

    @Override
    public void onInfo(String line) { engine.handleJavaLine(this, line); }

    @Override
    public void onBestMove(String move, String ponder) {
        engine.handleJavaLine(this, "bestmove " + (move == null || move.isEmpty() ? "0000" : move)
                + (ponder == null || ponder.isEmpty() ? "" : " ponder " + ponder));
    }

}

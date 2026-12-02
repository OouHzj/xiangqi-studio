package hsh.ou.zz;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;

/** UCI process for a fresh desktop installation, using the phone's local search. */
public final class LocalEngineMain {
    private Board position = new Board();
    private int multiPv = 3;
    private long generation;
    private XqSearch search;

    public static void main(String[] args) throws IOException {
        new LocalEngineMain().run();
    }
    private void run() throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        for (String line; (line = in.readLine()) != null;) {
            String[] words = line.trim().split("\\s+");
            switch (words[0]) {
                case "uci" -> {
                    System.out.println("id name Xiangqi Studio Java");
                    System.out.println("option name MultiPV type spin default 3 min 1 max 10");
                    System.out.println("uciok");
                }
                case "isready" -> System.out.println("readyok");
                case "position" -> {
                    Board b = PositionCmd.parse(line);
                    if (b != null) { invalidate(); position = b; }
                }
                case "setoption" -> {
                    if (words.length == 5 && words[2].equalsIgnoreCase("MultiPV"))
                        multiPv = number(words[4], 3);
                }
                case "go" -> {
                    int depth = 0, millis = 0;
                    for (int i = 1; i < words.length; i++) {
                        if (words[i].equals("infinite")) millis = Integer.MAX_VALUE;
                        else if (words[i].equals("depth") && i+1 < words.length) depth = number(words[++i], 0);
                        else if (words[i].equals("movetime") && i+1 < words.length) millis = number(words[++i], 0);
                    }
                    go(depth,millis);
                }
                case "stop" -> { if (search != null) search.stop(); }
                case "quit" -> { invalidate(); return; }
            }
        }
        invalidate();
    }
    private synchronized void invalidate() {
        generation++;
        if (search != null) { search.stop(); search = null; }
    }
    private synchronized void publish(long id, String line) {
        if (generation == id) System.out.println(line);
    }
    private void go(int depth, int millis) {
        invalidate();
        long id = generation;
        search = new XqSearch(new XqSearch.Sink() {
            public void onInfo(String line) { publish(id, line); }
            public void onBestMove(String move, String ignored) {
                publish(id, "bestmove " + (move.isEmpty() ? "0000" : move));
            }
        });
        search.setBoard(position);
        search.setMultiPv(multiPv);
        search.go(depth, millis);
    }
    private static int number(String word, int fallback) {
        try { return Integer.parseInt(word); }
        catch (NumberFormatException ignored) { return fallback; }
    }
}

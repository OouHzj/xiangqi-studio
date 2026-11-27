package com.xiangqi.studio.shared.uci;

import java.util.List;

/** UCI 命令构造。所有方法都做换行过滤，避免把用户输入拼进协议。 */
public final class UciCommand {

    private UciCommand() {
    }

    public static String uci() {
        return "uci";
    }

    public static String isReady() {
        return "isready";
    }

    public static String setOption(String name, String value) {
        String n = safe(name);
        String v = value == null ? "" : safe(value);
        return "setoption name " + n + " value " + v;
    }

    public static String position(String fen, List<String> moves) {
        StringBuilder sb = new StringBuilder("position fen ").append(safe(fen));
        if (moves != null && !moves.isEmpty()) {
            sb.append(" moves");
            for (String m : moves) {
                if (UciInfo.isMoveToken(m)) {
                    sb.append(' ').append(m);
                }
            }
        }
        return sb.toString();
    }

    public static String goDepth(int depth) {
        return "go depth " + Math.max(1, depth);
    }

    public static String goMovetime(long millis) {
        return "go movetime " + Math.max(1L, millis);
    }

    public static String goNodes(long nodes) {
        return "go nodes " + Math.max(1L, nodes);
    }

    public static String goInfinite() {
        return "go infinite";
    }

    public static String goMovetimeSearchMoves(long millis, List<String> moves) {
        StringBuilder sb = new StringBuilder("go movetime ").append(Math.max(1L, millis));
        if (moves != null && !moves.isEmpty()) {
            sb.append(" searchmoves");
            for (String m : moves) {
                if (UciInfo.isMoveToken(m)) {
                    sb.append(' ').append(m);
                }
            }
        }
        return sb.toString();
    }

    public static String stop() {
        return "stop";
    }

    public static String quit() {
        return "quit";
    }

    private static String safe(String s) {
        if (s == null) {
            return "";
        }
        return s.replace('\r', ' ').replace('\n', ' ').trim();
    }
}

package com.xiangqi.studio.shared.net;

import java.util.ArrayList;
import java.util.List;

/**
 * 局域网分析桥的线协议：一行一个 JSON，请求/响应都只有一个扁平对象。
 * 桌面（服务端）与安卓（客户端）共用这一份，避免两边解析各写一套。
 *
 * 请求：{"v":1,"token":"123456","fen":"...","depth":18,"movetime":0}
 * 响应：{"ok":true,"bestmove":"h2e2","depth":18,"score":12,"mate":null,"pv":["h2e2","h9g7"]}
 * 失败：{"ok":false,"error":"bad token"}
 */
public final class LanProtocol {

    public static final int VERSION = 1;

    private LanProtocol() {
    }

    public static final class Req {
        public final String token;
        public final String fen;
        public final int depth;
        public final long movetime;

        public Req(String token, String fen, int depth, long movetime) {
            this.token = token == null ? "" : token;
            this.fen = fen == null ? "" : fen;
            this.depth = depth;
            this.movetime = movetime;
        }
    }

    public static final class Result {
        public final String bestmove;
        public final int depth;
        public final Integer score;
        public final Integer mate;
        public final List<String> pv;

        public Result(String bestmove, int depth, Integer score, Integer mate, List<String> pv) {
            this.bestmove = bestmove == null ? "" : bestmove;
            this.depth = depth;
            this.score = score;
            this.mate = mate;
            this.pv = pv == null ? new ArrayList<String>() : pv;
        }
    }

    /** 客户端解析用：ok=false 时 result 为 null。 */
    public static final class Reply {
        public final boolean ok;
        public final String error;
        public final Result result;

        public Reply(boolean ok, String error, Result result) {
            this.ok = ok;
            this.error = error;
            this.result = result;
        }
    }

    public static String request(String token, String fen, int depth, long movetime) {
        return "{\"v\":" + VERSION
                + ",\"token\":" + quote(token)
                + ",\"fen\":" + quote(fen)
                + ",\"depth\":" + depth
                + ",\"movetime\":" + movetime + "}";
    }

    public static Req parseRequest(String line) {
        if (line == null) throw new IllegalArgumentException("empty request");
        String fen = text(line, "fen");
        if (fen == null || fen.isEmpty()) throw new IllegalArgumentException("missing fen");
        return new Req(text(line, "token"), fen,
                integer(line, "depth", 18), lng(line, "movetime", 0));
    }

    /** 解析服务端返回的一行；格式不对时返回 ok=false。 */
    public static Reply parseResponse(String line) {
        if (line == null || line.isEmpty()) return new Reply(false, "empty response", null);
        String okText = text(line, "ok");
        boolean ok = "true".equals(okText) || line.contains("\"ok\":true");
        if (!ok) {
            String err = text(line, "error");
            return new Reply(false, err == null ? "remote error" : err, null);
        }
        List<String> pv = pvList(line);
        Integer score = has(line, "score") ? integer(line, "score", 0) : null;
        Integer mate = has(line, "mate") ? integer(line, "mate", 0) : null;
        return new Reply(true, null, new Result(text(line, "bestmove"),
                integer(line, "depth", 0), score, mate, pv));
    }

    public static String response(Result r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"ok\":true,\"bestmove\":").append(quote(r.bestmove))
                .append(",\"depth\":").append(r.depth)
                .append(",\"score\":").append(r.score == null ? "null" : r.score.toString())
                .append(",\"mate\":").append(r.mate == null ? "null" : r.mate.toString())
                .append(",\"pv\":[");
        for (int i = 0; i < r.pv.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(quote(r.pv.get(i)));
        }
        return sb.append("]}").toString();
    }

    public static String error(String message) {
        return "{\"ok\":false,\"error\":" + quote(message) + "}";
    }

    // ---- 极简 JSON 扫描：只支持扁平对象里的字符串/数字 ----

    public static String text(String json, String key) {
        int k = keyIndex(json, key);
        if (k < 0) return null;
        int colon = json.indexOf(':', k + key.length() + 2);
        if (colon < 0) return null;
        int p = colon + 1;
        while (p < json.length() && Character.isWhitespace(json.charAt(p))) p++;
        if (p >= json.length() || json.charAt(p) != '"') return null;
        StringBuilder sb = new StringBuilder();
        for (int q = p + 1; q < json.length(); q++) {
            char c = json.charAt(q);
            if (c == '\\' && q + 1 < json.length()) {
                char n = json.charAt(++q);
                if (n == 'n') sb.append('\n');
                else if (n == 't') sb.append('\t');
                else sb.append(n);
                continue;
            }
            if (c == '"') return sb.toString();
            sb.append(c);
        }
        return null;
    }

    public static boolean has(String json, String key) {
        return keyIndex(json, key) >= 0 && !json.contains("\"" + key + "\":null");
    }

    public static int integer(String json, String key, int def) {
        long v = lng(json, key, def);
        if (v > Integer.MAX_VALUE) return Integer.MAX_VALUE;
        if (v < Integer.MIN_VALUE) return Integer.MIN_VALUE;
        return (int) v;
    }

    public static long lng(String json, String key, long def) {
        int k = keyIndex(json, key);
        if (k < 0) return def;
        int colon = json.indexOf(':', k + key.length() + 2);
        if (colon < 0) return def;
        int p = colon + 1;
        while (p < json.length() && Character.isWhitespace(json.charAt(p))) p++;
        int e = p;
        while (e < json.length() && "-+0123456789".indexOf(json.charAt(e)) >= 0) e++;
        if (e == p) return def;
        try {
            return Long.parseLong(json.substring(p, e));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static List<String> pvList(String json) {
        List<String> out = new ArrayList<String>();
        int k = json.indexOf("\"pv\":");
        if (k < 0) return out;
        int open = json.indexOf('[', k);
        int close = json.indexOf(']', open + 1);
        if (open < 0 || close < 0) return out;
        String body = json.substring(open + 1, close).trim();
        if (body.isEmpty()) return out;
        for (String part : body.split(",")) {
            String s = part.trim();
            if (s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
                s = s.substring(1, s.length() - 1);
            }
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static int keyIndex(String json, String key) {
        if (json == null) return -1;
        return json.indexOf("\"" + key + "\"");
    }

    public static String quote(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else sb.append(c);
        }
        return sb.append('"').toString();
    }
}

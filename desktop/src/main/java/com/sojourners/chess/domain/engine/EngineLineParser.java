package com.sojourners.chess.domain.engine;

import com.sojourners.chess.model.ThinkData;

import java.util.ArrayList;
import java.util.List;

/**
 * 引擎输出一行 -&gt; 事件列表，语义原样移植自现实现 {@code Engine.thinkDetail:216-287}
 * 与 {@code Engine.bestMove:200-215}。
 *
 * <p>唯一的行为差别：行尾正好是 {@code score} 时，旧代码无保护地读 {@code str[i + 1]}
 * 会数组越界；本实现把越界当作"没有下一个 token"。
 *
 * <p>值得记一笔的是"不要写得更干净"：旧实现用一条 flag 状态机跨 token 传值，
 * 置位后会一路跳过非数字 token 直到遇到第一个数字，所以 {@code score cp 34} 取到 34、
 * {@code score abc cp 5} 也取到 5。改成"只读关键字紧邻的下一个 token"看似更严谨，
 * 实际会让 {@code score cp} 这种最常见格式整个解析不出来 —— 本类第一版就栽在这里，
 * 被 parsesFullInfoLine 抓到。
 *
 * <p>明细为空则不产出事件 —— 这条平凡性必须保留，否则 UI 会被大量空 info 行刷屏
 * （旧代码同样是 {@code if (td.getDetail().size() > 0)} 才回调）。
 */
public final class EngineLineParser {

    private EngineLineParser() {
    }

    public static List<EngineEvent> parse(String line) {
        if (line == null || line.isBlank()) {
            return List.of();
        }
        if (line.startsWith("bestmove")) {
            return parseBestMove(line.split(" "));
        }
        // 现实现的 reader 线程只把含 depth 或 nps 的行送进 thinkDetail（Engine:82-86）
        if (!line.contains("depth") && !line.contains("nps")) {
            return List.of();
        }
        return parseInfo(line.split(" "));
    }

    private static List<EngineEvent> parseBestMove(String[] t) {
        if (t.length < 2 || !isWellFormedMove(t[1])) {
            return List.of();
        }
        String ponder = t.length == 4 ? t[3] : null;
        return List.of(new EngineEvent.BestMove(t[1], ponder, false));
    }

    private static List<EngineEvent> parseInfo(String[] t) {
        ThinkData td = new ThinkData();
        List<String> detail = new ArrayList<>();
        td.setDetail(detail);
        boolean clearStop = false;
        long reportedTime = -1L;

        // 原样移植旧 Engine.thinkDetail:219-271 的 flag 状态机。
        // 关键不在"有没有 flag"，而在它置位后会【一路跳过非数字 token 直到遇到第一个数字】：
        // 所以 "score cp 34" 取到 34、"depth abc 5" 取到 5。
        // 改成"只读紧邻的下一个 token"会让 score cp 这种最常见格式整个解析不出来
        // ——本类第一版就犯了这个错，被 parsesFullInfoLine 抓到。
        int flag = 0;
        for (int i = 0; i < t.length; i++) {
            if (flag != 0) {
                if (flag == 6) {
                    detail.add(t[i]);
                } else if (isNumber(t[i])) {
                    switch (flag) {
                        case 1 -> td.setNps(Long.valueOf(t[i]));
                        case 2 -> {
                            long v = Long.parseLong(t[i]);
                            td.setTime(v);
                            reportedTime = v;
                            // 旧 Engine:276-279 的两条协商之一。另一条 time < 上一次的 time
                            // 是有状态的，归 EngineSession 用 reportedTime 去判。
                            if (v > 0 && v < 70) {
                                clearStop = true;
                            }
                        }
                        case 3 -> {
                            int depth = Integer.parseInt(t[i]);
                            td.setDepth(depth);
                            if (depth < 5) {
                                clearStop = true;
                            }
                        }
                        case 4 -> td.setMate(Integer.valueOf(t[i]));
                        case 5 -> td.setScore(Integer.valueOf(t[i]));
                        case 7 -> td.setPv(Integer.valueOf(t[i]));
                        default -> {
                        }
                    }
                    flag = 0;
                }
                continue;
            }
            switch (t[i]) {
                case "depth" -> flag = 3;
                case "score" -> flag = "mate".equals(at(t, i + 1)) ? 4 : 5;
                case "mate" -> flag = 4;
                case "nps" -> flag = 1;
                case "time" -> flag = 2;
                case "pv" -> flag = 6;
                case "multipv" -> flag = 7;
                default -> {
                }
            }
        }

        if (detail.isEmpty()) {
            return List.of();
        }
        return List.of(new EngineEvent.Info(td, clearStop, reportedTime));
    }

    /** 越界时返回空串，等价于"这一行到这就没了"。旧代码在此处读 str[i+1] 会数组越界。 */
    private static String at(String[] t, int i) {
        return i < t.length ? t[i] : "";
    }

    /** 与旧 StringUtils.isDigit 的用途等价：纯数字才算数。 */
    private static boolean isNumber(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** 与现实现 Engine.validateMove:188-199 逐条一致。 */
    private static boolean isWellFormedMove(String move) {
        if (move == null || move.length() != 4) {
            return false;
        }
        if (move.charAt(0) < 'a' || move.charAt(0) > 'i'
                || move.charAt(2) < 'a' || move.charAt(2) > 'i') {
            return false;
        }
        return move.charAt(1) >= '0' && move.charAt(1) <= '9'
                && move.charAt(3) >= '0' && move.charAt(3) <= '9';
    }
}

package com.sojourners.chess.domain.engine;


import java.util.List;

/**
 * 引擎命令渲染，纯函数。
 *
 * <p>期望值不是设计出来的，而是从现实现 {@code Engine.analysis(String,List,List)} 与
 * {@code Engine:94-102} 的行为抄来的，并由 {@code TranscriptCaptureTest} 对着真进程钉住。
 *
 * <p>两条刻意保留的既有行为：
 * <ul>
 *   <li>只有握手那一句区分 uci/ucci，其余命令一律按 UCI 形态发。也就是说
 *       对 UCCI 引擎它也照发 {@code position fen}、{@code go movetime} 这些 UCI 动词。
 *   <li>searchmoves 是拼在 go 命令尾巴上的，不是独立一行。
 * </ul>
 *
 * <p>本类 import 了 legacy 的 {@code Engine.AnalysisModel}，看起来违反 spec §5 的
 * "domain 不依赖 legacy"，但那是 spec §4 逼出来的：{@code Engine$AnalysisModel} 这个
 * 嵌套枚举的全限定名被烘进用户的 properties 文件，搬走或另立一份枚举就会让老配置
 * 反序列化失败（spec §4 的"升级即崩溃"路径）。迁移器落地前只能引用它。
 */
public final class UciCodec {

    private UciCodec() {
    }

    /** 现实现用平台行分隔符写管道；改它等于改发到引擎 stdin 的字节。 */
    public static String lineSeparator() {
        return System.getProperty("line.separator");
    }

    public static String handshake(String protocol) {
        return protocol;
    }

    public static String setOption(String protocol, String name, String value) {
        return "uci".equals(protocol)
                ? "setoption name " + name + " value " + value
                : "setoption " + name + " " + value;
    }

    public static String position(String fen, List<String> moves) {
        StringBuilder sb = new StringBuilder();
        sb.append("position fen ").append(fen);
        if (moves != null && !moves.isEmpty()) {
            sb.append(" moves");
            for (String move : moves) {
                sb.append(' ').append(move);
            }
        }
        return sb.toString();
    }

    /** 空或 null 时返回空串：现实现就是靠这个空串拼在 go 后面实现"不带 searchmoves"的。 */
    public static String searchMoves(List<String> tacticList) {
        if (tacticList == null || tacticList.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(" searchmoves");
        for (String tactic : tacticList) {
            sb.append(' ').append(tactic);
        }
        return sb.toString();
    }

    public static String go(Engine.AnalysisModel model, long value, String searchMovesSuffix) {
        String head = switch (model) {
            case FIXED_STEPS -> "go depth " + value;
            case FIXED_TIME -> "go movetime " + value;
            case FIXED_NODES -> "go nodes " + value;
            case INFINITE -> "go infinite";
        };
        return head + searchMovesSuffix;
    }

    public static String stop() {
        return "stop";
    }

    public static String quit() {
        return "quit";
    }

    public static String isReady() {
        return "isready";
    }
}

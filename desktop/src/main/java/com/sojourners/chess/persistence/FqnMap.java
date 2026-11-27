package com.sojourners.chess.persistence;

import java.util.Map;

/**
 * 老类名 → 新类名。阶段 3 搬家时，磁盘上的旧文件里写的是老名字，必须在读的一刻翻译回来。
 *
 * <p>纯数据 + 纯函数，不碰 IO，这样映射表本身可被单测覆盖。
 * 键值都用<b>二进制名</b>（点分隔，内部类用 {@code $}），与 {@code Class.getName()} 一致。
 */
public final class FqnMap {

    /** 空表：只挂管道、不改任何名字。测试用它来确认"未映射的名字原样解析"。 */
    public static final FqnMap IDENTITY = new FqnMap(Map.of());

    /**
     * 生产用的那一张表。两个读取口（{@code config.Properties} 与
     * {@code manual.TxqChessManualImpl}）都从这里取，所以搬家只需要加一行，
     * 不必再碰 IO 代码。
     *
     * <p>每做计划 Task 4 的一步搬家，就在这里加一条 {@code 老名 → 新名}；
     * 加完必须跑 {@code PreMoveFormatFixtureTest#fixtureReadsBackThroughTheLegacyMap}，
     * 用<b>搬家前</b>固化的字节读出<b>搬家后</b>的对象，并让同类的
     * {@code withoutTheMapTheSameBytesFailToRead} 证明这份字节里确实还带着老名字。
     * 需要登记的名字以 {@code FrozenFormatProbeTest.FROZEN} 为准，那里是单一事实源。
     */
    public static final FqnMap LEGACY = new FqnMap(Map.of(
            // Task 4a：2026-09-19 从 openbook 搬进 domain.openbook。
            "com.sojourners.chess.openbook.MoveRule",
            "com.sojourners.chess.domain.openbook.MoveRule",
            // Task 4b：2026-09-19 从 model 搬进 domain.engine。
            "com.sojourners.chess.model.EngineConfig",
            "com.sojourners.chess.domain.engine.EngineConfig",
            // Task 4c：2026-09-19 从 enginee 搬进 domain.engine；内嵌枚举跟着一起换名。
            "com.sojourners.chess.enginee.Engine$AnalysisModel",
            "com.sojourners.chess.domain.engine.Engine$AnalysisModel"));

    private final Map<String, String> oldToNew;

    public FqnMap(Map<String, String> oldToNew) {
        this.oldToNew = Map.copyOf(oldToNew);
    }

    /**
     * 翻译一个名字；表里没有的原样返回。
     *
     * <p>数组要单独处理：{@code [Lcom.foo.Bar;} 里能映射的是中段的元素类型，
     * 前后缀必须原样接回去。{@code [I} 这类原始类型数组没有可映射的名字，直接返回。
     */
    public String map(String name) {
        if (name == null || oldToNew.isEmpty()) {
            return name;
        }
        int dims = 0;
        while (dims < name.length() && name.charAt(dims) == '[') {
            dims++;
        }
        String rest = name.substring(dims);
        boolean reference = rest.startsWith("L") && rest.endsWith(";");
        String core = reference ? rest.substring(1, rest.length() - 1) : rest;
        String mapped = oldToNew.getOrDefault(core.replace('/', '.'), null);
        if (mapped == null) {
            return name;
        }
        StringBuilder out = new StringBuilder(name.length());
        out.append("[".repeat(dims));
        if (reference) {
            out.append('L').append(mapped).append(';');
        } else {
            out.append(mapped);
        }
        return out.toString();
    }

    public boolean isEmpty() {
        return oldToNew.isEmpty();
    }
}

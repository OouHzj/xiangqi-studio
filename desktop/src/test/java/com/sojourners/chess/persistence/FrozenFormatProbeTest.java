package com.sojourners.chess.persistence;

import com.sojourners.chess.config.Properties;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 钉住"哪些类名已经落在用户磁盘上"。
 *
 * <p>配置与棋谱都是 Java 原生序列化流，流里写着类的<b>全限定名</b>与字段名。改包名或类名
 * 不会有任何编译错误，只会在用户下次启动时读出 {@code InvalidClassException}——而
 * {@code Properties.getInstance()} 的 catch 之后把 null 交出去（BC-6），于是启动即全站 NPE
 * 且不可恢复。这个测试就是让那次改名在 CI 上变红，因为红比砖便宜。
 *
 * <p>冻结集按<b>类型图</b>算，不按某一份样本算：样本里 null 掉的字段不会进字节，
 * 照抄样本就会漏（阶段 3 计划里已经栽过一次）。
 */
class FrozenFormatProbeTest {

    private static final Set<String> FROZEN = Set.of(
            "com.sojourners.chess.config.Properties",
            "com.sojourners.chess.config.Properties$ColorTheme",
            "com.sojourners.chess.board.ChessBoard$BoardSize",
            "com.sojourners.chess.board.ChessBoard$BoardStyle",
            "com.sojourners.chess.domain.engine.EngineConfig",
            "com.sojourners.chess.domain.engine.Engine$AnalysisModel",
            "com.sojourners.chess.domain.openbook.MoveRule",
            "com.sojourners.chess.manual.ChessManual",
            "com.sojourners.chess.model.ManualRecord");

    /**
     * 流里同一个类有两种写法，只认一种会静默漏掉整类名字：
     * <ul>
     *   <li>对象自身的类名（TC_CLASSDESC）用<b>点</b>：{@code com.sojourners.x.Properties}</li>
     *   <li>字段类型描述符用<b>斜杠 + L…; 包裹</b>：{@code Lcom/sojourners/x/MoveRule;}</li>
     * </ul>
     * 所以根类名与枚举字段名来自两种不同形态，正则必须同时吃下再归一。
     */
    private static final Pattern DESCRIPTOR =
            Pattern.compile("L?com[./]sojourners[./][a-zA-Z0-9_$/\\.\\[\\]]*;?");

    /**
     * 每种被冻结的类型各出一个代表值，少一种就漏一种。
     * 与 {@link PreMoveFormatFixtureTest#graph()} 同源——夹具和断言必须一起漂移。
     */
    private static List<Object> representatives() {
        return PreMoveFormatFixtureTest.graph();
    }

    /** 冻结集的唯一事实源。{@code FqnMap.LEGACY} 与夹具测试都以它为准。 */
    static Set<String> frozen() {
        return FROZEN;
    }

    @Test
    void everyFrozenTypeNameAppearsInItsOwnByteStream() throws Exception {
        Set<String> seen = new TreeSet<>();
        for (Object o : representatives()) {
            seen.addAll(descriptorsIn(o));
        }
        assertEquals(FROZEN, seen,
                "磁盘格式变了。要么在 FqnMap 里补上老名→新名的映射，要么别改这个名字");
    }

    /**
     * 往 {@code Properties} 新加一个项目类型字段时，这条先红——它断言的是"可达 ⊆ 已知"而非相等。
     * 新字段哪怕在默认实例里是 null 也逃不掉：字段类型描述符是无条件写进流的。
     */
    @Test
    void defaultConfigReachesNoUnknownProjectType() throws Exception {
        Set<String> seen = descriptorsIn(Properties.getInstance());
        Set<String> unknown = new TreeSet<>(seen);
        unknown.removeAll(FROZEN);
        assertTrue(unknown.isEmpty(),
                "配置图里出现了未登记的类型名，搬家前必须先加进 FqnMap 与 FROZEN: " + unknown);
    }

    private static Set<String> descriptorsIn(Object graph) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(buf)) {
            out.writeObject(graph);
        }
        Set<String> out = new TreeSet<>();
        Matcher m = DESCRIPTOR.matcher(buf.toString("ISO-8859-1"));
        while (m.find()) {
            String name = m.group();
            if (name.startsWith("L")) {
                name = name.substring(1);
            }
            if (name.endsWith(";")) {
                name = name.substring(0, name.length() - 1);
            }
            out.add(name.replace('/', '.'));
        }
        return out;
    }
}

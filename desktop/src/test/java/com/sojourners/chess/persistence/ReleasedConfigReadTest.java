package com.sojourners.chess.persistence;

import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.config.Properties;
import com.sojourners.chess.domain.engine.Engine;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.domain.openbook.MoveRule;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 拿真实发布版写出的配置文件，喂给当前代码读。
 *
 * <p>阶段 3 全部搬家工作的地基：配置文件是 Java 原生序列化流，里面写死了全限定名。
 * 这几条还绿，才说明"当前代码读得开用户手上那份"。
 *
 * <p><b>只读</b>。测试路径上绝不写这个文件——它是用户资产，不是测试夹具。
 * 样本里有本机路径与窗口尺寸，所以不进版本库，用外部路径引用；没有样本的机器按跳过处理。
 *
 * <p>Task 4a 之后本类一律走 {@link RemappingObjectInputStream}：那份文件里的
 * {@code openbook.MoveRule} 是老名字，裸流已经不认得了。
 */
class ReleasedConfigReadTest {

    private static Path releasedConfig() {
        String fromProp = System.getProperty("tchess.releasedConfig");
        if (fromProp == null || fromProp.isBlank()) {
            fromProp = System.getenv("TCHESS_RELEASED_CONFIG");
        }
        return Path.of(fromProp == null || fromProp.isBlank()
                ? "E:/tchess_V1.9/properties" : fromProp).toAbsolutePath();
    }

    private static Properties readReleased() throws Exception {
        Path file = requireSample();
        return RemappingObjectInputStream.read(file.toFile(),
                RemappingObjectInputStream.Format.CONFIG, Properties.class);
    }

    @Test
    void releasedV19ConfigStillDeserializesIntoCurrentClass() throws Exception {
        Properties p = readReleased();

        assertNotNull(p.getBoardSize(), "boardSize 没解出来——ChessBoard$BoardSize 的名字或枚举常量变了");
        assertNotNull(p.getAnalysisModel(), "analysisModel 没解出来——Engine$AnalysisModel 是搬家的高危项");
        assertNotNull(p.getEngineConfigList(), "engineConfigList 为 null 会让调用点 NPE");
        assertEquals(3, p.getEngineConfigList().size(),
                "引擎列表读少了——EngineConfig 的映射或字段对不上");
        System.out.println("released-config-probe: boardSize=" + p.getBoardSize()
                + " analysisModel=" + p.getAnalysisModel()
                + " moveRule=" + p.getMoveRule()
                + " engines=" + p.getEngineConfigList().size()
                + " colorTheme=" + p.getColorTheme());
    }

    /**
     * 搬家前从同一份文件实测到的引擎列表，原样记在这里当黄金值：
     * <pre>
     *   pikafish-bmi2.exe          uci  options=17
     *   pikafish-sse41-popcnt.exe  uci  options=17
     *   pikafish-avxvnni.exe       uci  options=17
     * </pre>
     *
     * <p>连 {@code options} 的条数一起断言，是因为它测的是最容易静默丢的一环：
     * 列表元素本身、以及元素里那个嵌套的 {@code LinkedHashMap<String,String>}。
     * 断言里不写 path——那是本机目录，与格式无关。
     */
    @Test
    void nestedEngineConfigGraphKeepsEveryValue() throws Exception {
        List<EngineConfig> engines = readReleased().getEngineConfigList();

        assertEquals(List.of("pikafish-bmi2.exe", "pikafish-sse41-popcnt.exe",
                        "pikafish-avxvnni.exe"),
                engines.stream().map(EngineConfig::getName).toList(),
                "EngineConfig 搬进 domain.engine 之后名字对不上——字段没接上就是这种表现");
        for (EngineConfig ec : engines) {
            assertEquals("uci", ec.getProtocol(), ec.getName() + " 的协议不对");
            assertEquals(17, ec.getOptions().size(),
                    ec.getName() + " 的 setoption 列表丢了，嵌套 Map 没读回来");
            assertNotNull(ec.getPath(), ec.getName() + " 的 path 变 null 了，引擎再也起不来");
            assertTrue(ec.getPath().length() > 10, ec.getName() + " 的 path 不像个路径");
        }
    }

    /**
     * 搬家最怕的不是抛异常，而是<b>静默丢值</b>：字段类型描述符对不上时，
     * Java 序列化可以不报错、直接把该字段留成 null。所以逐个钉住搬家前实测到的值，
     * 而不是只断言"非 null"。
     *
     * <p>四条各自覆盖一种名字形态：搬过家的普通枚举（{@code MoveRule}，4a）、
     * 宿主类搬过家的内嵌枚举（{@code Engine$AnalysisModel}，4c——带 {@code $} 的那个，
     * 也是最容易漏的一种）、以及没搬过家应当原样读出的两个（{@code ChessBoard$BoardSize}、
     * {@code Properties$ColorTheme}）。
     */
    @Test
    void everyFrozenEnumFieldKeepsItsMeasuredValue() throws Exception {
        Properties p = readReleased();

        assertEquals(MoveRule.BEST_SCORE, p.getMoveRule(),
                "MoveRule 搬进 domain 之后这个字段没接上——正是最难发现的那种坏法");
        assertEquals(Engine.AnalysisModel.FIXED_STEPS, p.getAnalysisModel(),
                "Engine$AnalysisModel 跟着宿主搬家后没接上。带 $ 的名字漏掉最没知觉");
        assertEquals(ChessBoard.BoardSize.AUTOFIT_BOARD, p.getBoardSize(),
                "BoardSize 没搬过家，值却变了，说明映射把不该动的东西动了");
        assertEquals(Properties.ColorTheme.LIGHT, p.getColorTheme(), "ColorTheme 同上");
    }

    // 这里原本还有一条"挂上映射表读出来的图与裸流逐字节一致"。它已经在 Task 3
    // （表还是空表时）验证过并提交，现在表里有真条目，裸流反而读不动了。
    // 当时那份差分见 git 历史 f1a11dc 里的本文件。

    private static Path requireSample() {
        Path file = releasedConfig();
        Assumptions.assumeTrue(Files.isRegularFile(file),
                "没有发布版配置样本，跳过：" + file);
        return file;
    }
}

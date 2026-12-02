package com.sojourners.chess.persistence;

import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.config.Properties;
import com.sojourners.chess.domain.engine.Engine;
import com.sojourners.chess.manual.ChessManual;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.model.ManualRecord;
import com.sojourners.chess.domain.openbook.MoveRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "搬家之前"的字节夹具。
 *
 * <p>{@link FqnMap} 唯一有效的验证方式是拿<b>真旧字节</b>读<b>真新类</b>；替身枚举救不了字段类型
 * （见计划 Task 3 Step 3 的推演）。所以这份字节必须在任何类搬家<em>之前</em>生成并入库，
 * 之后就再也造不出第二份了——它记录的是 2026-09-19 那一刻的磁盘格式。
 *
 * <p>夹具里全是假路径（{@code E:/engines/fake.exe}）与默认值，<b>不含任何用户数据</b>，
 * 所以可以进版本库；发布版那份 {@code properties} 里有本机路径和窗口尺寸，不进库。
 */
class PreMoveFormatFixtureTest {

    static final Path FIXTURE = Path.of("src", "test", "resources", "persistence",
            "pre-move-graph.bin");

    /** 与维护夹具同源：改代表值 = 改夹具，两处在同一个文件里，不会走偏。 */
    static List<Object> graph() {
        requirePristineDefault();
        EngineConfig cfg = new EngineConfig("fake", "E:/engines/fake.exe", "uci",
                new LinkedHashMap<>(java.util.Map.of("MultiPV", "3")));
        ChessManual manual = new ChessManual();
        manual.setName("fixture");
        manual.setRed("红方");
        manual.setBlack("黑方");
        manual.setFenCode("rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w");
        manual.setHead(new ManualRecord(1, "b0c2", "马二进三"));
        return List.of(Properties.getInstance(), cfg, manual, MoveRule.BEST_SCORE,
                Engine.AnalysisModel.FIXED_TIME, ChessBoard.BoardSize.AUTOFIT_BOARD,
                ChessBoard.BoardStyle.DEFAULT, Properties.ColorTheme.LIGHT);
    }

    /**
     * {@code Properties.getInstance()} 读的是 {@code target/classes/properties}——
     * 平时那儿没有文件，它给出默认实例；但谁要是正常关过一次 GUI（走 {@code save()}），
     * 那儿就留下一份真实配置，本类的"格式快照"会悄悄变成"某个人的设置"，夹具也就作废了。
     * 与其读出一份含义不同的字节，不如当场说清楚。
     */
    private static void requirePristineDefault() {
        Path stray = Path.of("target", "classes", "properties");
        assertTrue(Files.notExists(stray),
                "发现 " + stray.toAbsolutePath() + " —— 那是上一次正常运行留下的用户配置。"
                        + "夹具必须建立在『默认实例』之上，请先把它挪走再跑（别删，那是真实数据）。");
    }

    /**
     * 只在维护夹具时手动跑一次：
     * {@code mvn -o test -Dtest=PreMoveFormatFixtureTest -Dpersistence.regenFixture=true}
     */
    @Test
    @EnabledIfSystemProperty(named = "persistence.regenFixture", matches = "true")
    void regenerateFixture() throws Exception {
        Files.createDirectories(FIXTURE.getParent());
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(buf)) {
            for (Object o : graph()) {
                out.writeObject(o);
            }
        }
        Files.write(FIXTURE, buf.toByteArray());
        System.out.println("fixture-regenerated: " + FIXTURE + " " + buf.size() + " 字节");
    }

    /**
     * 常态断言：这份"搬家前"的字节必须还能读回来，而且读出来的就是<b>搬家后</b>的那些类。
     *
     * <p>这就是 {@link FqnMap#LEGACY} 的端到端验证——替身枚举那种近似测不出真问题
     * （见计划 Task 3 Step 3），只有拿真旧字节才作数。
     */
    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void fixtureReadsBackThroughTheLegacyMap() throws Exception {
        byte[] bytes = Files.readAllBytes(FIXTURE);

        // 1) 字节里的名字过一遍映射表，应当恰好等于当前冻结集。
        //    这条在所有搬家做完之后仍然成立，因为两边都跟着搬家走。
        Set<String> names = new TreeSet<>();
        Matcher m = Pattern.compile("L?com[./]sojourners[./][a-zA-Z0-9_$/\\.\\[\\]]*;?")
                .matcher(new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1));
        while (m.find()) {
            String n = m.group();
            if (n.startsWith("L")) {
                n = n.substring(1);
            }
            if (n.endsWith(";")) {
                n = n.substring(0, n.length() - 1);
            }
            names.add(FqnMap.LEGACY.map(n.replace('/', '.')));
        }
        assertEquals(FrozenFormatProbeTest.frozen(), names,
                "夹具里的名字翻译不完：LEGACY 表缺条目");

        // 2) 真读一遍，逐对象核对类型与值。
        List<Class<?>> expected = List.of(Properties.class, EngineConfig.class,
                ChessManual.class, MoveRule.class, Engine.AnalysisModel.class,
                ChessBoard.BoardSize.class, ChessBoard.BoardStyle.class,
                Properties.ColorTheme.class);
        try (ObjectInputStream in = new RemappingObjectInputStream(
                new ByteArrayInputStream(bytes), FqnMap.LEGACY)) {
            for (int i = 0; i < expected.size(); i++) {
                Object back = in.readObject();
                assertEquals(expected.get(i), back.getClass(),
                        "第 " + i + " 个对象没落到搬家后的类上");
            }
        }
    }

    /**
     * 反面对照：把映射表拿掉，同一份字节就读不出来了。
     *
     * <p>少了这条，上一条可能只是"恰好没换名所以当然对"。有它才说明 {@link FqnMap#LEGACY}
     * 真的在起作用，而不是夹具自己已经跟着搬过家。
     */
    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void withoutTheMapTheSameBytesFailToRead() throws Exception {
        assertTrue(Files.isRegularFile(FIXTURE), "夹具缺失: " + FIXTURE.toAbsolutePath());
        byte[] bytes = Files.readAllBytes(FIXTURE);

        assertThrows(Exception.class, () -> {
            try (ObjectInputStream in = new RemappingObjectInputStream(
                    new ByteArrayInputStream(bytes), FqnMap.IDENTITY)) {
                in.readObject();   // Properties，它的 moveRule 字段就带着老名字
            }
        }, "去掉映射表居然还能读，说明夹具里根本没有老名字，整个夹具作废");
    }
}

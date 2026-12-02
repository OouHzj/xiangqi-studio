package com.sojourners.chess.openbook;

import com.sojourners.chess.core.codec.FenCodec;
import com.sojourners.chess.core.hash.PositionHasher;
import com.sojourners.chess.core.legacy.LegacyBoard;
import com.sojourners.chess.model.BookData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 开局库查询的基准夹具。
 *
 * <p>Bh/Pf 两份实现约 95% 相同，合成一个是本阶段风险最高的一步：查询结果直接决定
 * 机器人走哪一步。所以先把【现在的】实现跑出来的结果固化成 baseline.txt，换实现之后
 * 逐行比对。套路与阶段 1 的 golden.tsv、阶段 2 的命令转录一样——
 * 基准必须在动手之前录，之后再也录不出来。
 *
 * <p><b>基准是合成的</b>：本机没有任何真实 {@code .obk}/{@code .pfBook} 样本
 * （已 find 确认）。所以它证明的是"同一份字节上，新旧实现给出同样结果"，
 * <em>不是</em>"能读真实开局库"。真实库的列亲和性无从得知，因此两种都建
 * （{@code vkey INTEGER} 与不声明类型）：若等价性只在其中一种下成立，
 * 那它就是押在了一个没验证过的 schema 假设上。这条限制同时写进阶段结论。
 */
class OpenBookBaselineTest {

    private static final Path DIR = Path.of("target", "openbook-fixture").toAbsolutePath();
    private static final Path BASELINE = Path.of("src", "test", "resources", "openbook",
            "baseline.txt");

    /** 一个被查的局面对：棋盘 cells、行棋方、以及实现会去查的两个 key。 */
    private record Sample(char[][] cells, boolean redGo, long plainKey, long mirroredKey) {
    }

    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void currentImplementationsStillMatchTheCommittedBaseline() throws Exception {
        List<String> actual = capture();
        assertTrue(Files.isRegularFile(BASELINE), "基准缺失：" + BASELINE.toAbsolutePath()
                + "。用 -Dopenbook.regenBaseline=true 跑一次，人工过目再生成。");
        List<String> expected = Files.readAllLines(BASELINE, StandardCharsets.UTF_8);
        assertEquals(expected, actual,
                "现在的实现给出的查询结果与已提交基准不同——本次改动动了可观测行为");
    }

    /**
     * Bh 与 Pf 在<b>同样的行</b>上返回的条数不同（合成夹具上是 9 对 12），所以"95% 相同、
     * 直接合一"这个前提是错的。差在负 zobrist 那条分支：Bh 走
     * {@code cast(vkey as double) = <浮点字面量>}，有些 key 因此匹配不上；Pf 走
     * {@code vkey = <整数>}，全中。
     *
     * <p>这条断言的作用是把差异钉住：谁要是顺手把两个类"合并成一个 + 一个描述符"，
     * 就必须先在这里选一边，而那是在改机器人会走哪一步——属行为变更，得单独签字，
     * 不能算重构。
     */
    @Test
    void bhAndPfDifferOnWhichRowsComeBack() throws Exception {
        List<Sample> samples = samples();
        List<Long> keys = new ArrayList<>();
        for (Sample sm : samples) {
            keys.add(sm.plainKey());
            keys.add(sm.mirroredKey());
        }
        Path obk = buildBook("bhobk", "diff-bh.obk", "INTEGER", keys);
        Path pf = buildBook("pfBook", "diff-pf.pfBook", "INTEGER", keys);

        int bh = query(new BhOpenBook(obk.toString()), samples, "Bh").size();
        int pfCount = query(new PfOpenBook(pf.toString()), samples, "Pf").size();

        assertTrue(pfCount > bh, "负 zobrist 那条分支本该让 Bh 少返回几条，实测 Bh=" + bh
                + " Pf=" + pfCount + "；差异消失了说明夹具或哈希变了，基准需要重录");
    }

    /** 只在录基准时手动跑一次。 */
    @Test
    @EnabledIfSystemProperty(named = "openbook.regenBaseline", matches = "true")
    void regenerateBaseline() throws Exception {
        List<String> lines = capture();
        Files.createDirectories(BASELINE.getParent());
        Files.write(BASELINE, lines, StandardCharsets.UTF_8);
        System.out.println("openbook-baseline: " + lines.size() + " 行");
    }

    private static List<String> capture() throws Exception {
        List<Sample> samples = samples();
        List<Long> keys = new ArrayList<>();
        for (Sample s : samples) {
            keys.add(s.plainKey());
            keys.add(s.mirroredKey());
        }
        assertTrue(keys.stream().anyMatch(k -> k < 0) && keys.stream().anyMatch(k -> k > 0),
                "样本没同时覆盖正负 zobrist，Bh 的 cast-as-double 分支就没测到: " + keys);
        // 曾经踩过一次：char[10][9] 用 arraycopy 只拷了行引用，六个样本共用一张棋盘，
        // 于是 keys 大量重复、基准里每组只剩一两个不同 key。覆盖度必须自己盯住。
        long distinct = keys.stream().distinct().count();
        assertTrue(distinct >= 10, "样本 zobrist 重复太多，覆盖不住：distinct=" + distinct
                + " / " + keys.size() + "，夹具八成又在悄悄共享状态");

        List<String> out = new ArrayList<>();
        for (String affinity : List.of("INTEGER", "NONE")) {
            Path obk = buildBook("bhobk", "bh-" + affinity + ".obk", affinity, keys);
            Path pf = buildBook("pfBook", "pf-" + affinity + ".pfBook", affinity, keys);
            out.addAll(query(new BhOpenBook(obk.toString()), samples, "Bh/" + affinity));
            out.addAll(query(new PfOpenBook(pf.toString()), samples, "Pf/" + affinity));
        }
        return out;
    }

    /** 造局面对：往左下角反复换子，哈希值正负自然都会出现。 */
    private static List<Sample> samples() {
        List<Sample> out = new ArrayList<>();
        char[][] cells = LegacyBoard.toCells(FenCodec.parse(FenCodec.INITIAL_FEN));
        for (int i = 0; i < 20 && out.size() < 6; i++) {
            cells[i % 10][0] = (char) (i % 2 == 0 ? 'R' : 'r');
            boolean redGo = i % 3 != 0;
            char[][] copy = deepCopy(cells);
            var p = LegacyBoard.fromCells(copy, redGo);
            out.add(new Sample(copy, redGo, PositionHasher.key(p, false),
                    PositionHasher.key(p, true)));
        }
        assertEquals(6, out.size(), "凑不够 6 个局面对，夹具生成逻辑有问题");
        return out;
    }

    private static Path buildBook(String table, String fileName, String affinity, List<Long> keys)
            throws Exception {
        Files.createDirectories(DIR);
        Path file = DIR.resolve(fileName);
        Files.deleteIfExists(file);

        String keyCol = "NONE".equals(affinity) ? "vkey" : "vkey INTEGER";
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file)) {
            try (Statement st = c.createStatement()) {
                st.executeUpdate("CREATE TABLE " + table + " (" + keyCol + ", vmove INTEGER,"
                        + " vscore INTEGER, vwin INTEGER, vdraw INTEGER, vlost INTEGER,"
                        + " vvalid INTEGER, vmemo TEXT)");
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO " + table + " VALUES (?,?,?,?,?,?,?,?)")) {
                int i = 0;
                for (long k : keys) {
                    // 每个 key 两行：一行 vvalid=1、一行 vvalid=0（验过滤）。
                    // memo 带序号，好让"结果串了 key"这种错一眼看得出。
                    for (int dup = 0; dup < 2; dup++) {
                        ps.setLong(1, k);
                        ps.setInt(2, validVmove(i));
                        ps.setInt(3, i - 5);
                        ps.setInt(4, 40 + i);
                        ps.setInt(5, 30 + dup);
                        ps.setInt(6, 10 + i);
                        ps.setInt(7, dup == 0 ? 1 : 0);
                        ps.setString(8, "row" + i + "_" + dup);
                        ps.addBatch();
                        i++;
                    }
                }
                ps.executeBatch();
            }
        }
        return file;
    }

    /** 深拷贝整张棋盘。{@code char[][]} 的 arraycopy 只拷行引用，浅拷贝会串改。 */
    private static char[][] deepCopy(char[][] src) {
        char[][] copy = new char[src.length][];
        for (int r = 0; r < src.length; r++) {
            copy[r] = src[r].clone();
        }
        return copy;
    }

    /** 全部能解成 ICCS 的 vmove（枚举 0..65535，90 个坐标编码在其中很稀疏）。 */
    private static List<Integer> usableVmoves() {
        if (VMOVES.isEmpty()) {
            for (int c = 0; c < 65536; c++) {
                String move = com.sojourners.chess.core.hash.ZobristTables.moveFromVmove(c, false);
                if (move != null && move.length() == 4 && move.charAt(0) >= 'a'
                        && move.charAt(2) >= 'a') {
                    VMOVES.add(c);
                }
            }
        }
        return VMOVES;
    }

    private static final java.util.List<Integer> VMOVES = new java.util.ArrayList<>();

    private static int validVmove(int seed) {
        List<Integer> usable = usableVmoves();
        assertTrue(usable.size() > 24, "可用 vmove 编码只有 " + usable.size() + " 个，夹具编码猜错了");
        return usable.get(seed % usable.size());
    }

    private static List<String> query(OpenBook book, List<Sample> samples, String label) {
        List<String> lines = new ArrayList<>();
        try {
            for (Sample s : samples) {
                for (BookData bd : book.get(s.cells(), s.redGo())) {
                    lines.add(label + "|" + bd.getMove() + "|" + bd.getScore() + "|"
                            + bd.getWinNum() + "|" + bd.getDrawNum() + "|" + bd.getLoseNum()
                            + "|" + bd.getWinRate() + "|" + bd.getNote() + "|" + bd.getSource());
                }
            }
        } finally {
            book.close();
        }
        return lines;
    }
}

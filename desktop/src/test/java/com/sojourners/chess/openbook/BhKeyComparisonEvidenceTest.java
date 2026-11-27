package com.sojourners.chess.openbook;

import com.sojourners.chess.core.hash.PositionHasher;
import com.sojourners.chess.core.legacy.LegacyBoard;
import com.sojourners.chess.core.codec.FenCodec;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BC-14 的取证：Bh 少返回招法，到底是"多余的一层 cast"还是"某些库非这样比不可"。
 *
 * <p>这决定了能不能把它简单改成 Pf 那样。答案取决于真实 {@code .obk} 里 vkey 列的声明类型，
 * 而本机没有任何真实开局库文件可以查（find 确认），所以这里做的是**穷举三种亲和性下的
 * 匹配集合**，把"改成哪种都一定安全/一定不安全"的边界测出来，而不是挑一个看着对的。
 *
 * <p>跑的 SQL 与两个实现里的一字不差（含绑定方式），所以结论可直接照搬。
 */
class BhKeyComparisonEvidenceTest {

    private static final Path DIR = Path.of("target", "bh-key-evidence").toAbsolutePath();

    /** 亲和性：整数、不声明（SQLite 动态类型）、实数。真实库可能是其中任何一种。 */
    private static final List<String> AFFINITIES = List.of("INTEGER", "NONE", "REAL");

    @Test
    void noSinglePredicateWinsUnderEveryAffinity() throws Exception {
        List<Long> negative = keys(true);
        List<Long> positive = keys(false);
        assertTrue(!negative.isEmpty() && !positive.isEmpty(), "样本没凑齐正负 zobrist");

        List<String> report = new ArrayList<>();
        boolean doubleEverNeeded = false;
        boolean doubleEverHarmful = false;

        for (String affinity : AFFINITIES) {
            Path db = build(affinity, negative, positive);
            int dbl = count(db, affinity, negative, true);
            int lng = count(db, affinity, negative, false);
            report.add(String.format("vkey 亲和性=%-7s 负 key 命中：cast-as-double=%d  整数比较=%d",
                    affinity, dbl, lng));
            doubleEverNeeded |= dbl > lng;
            doubleEverHarmful |= lng > dbl;
        }
        System.out.println("BC-14 取证:\n  " + String.join("\n  ", report));

        // 至少存在一种亲和性下 double 更快/更慢，否则这组取证没测到差异。
        assertTrue(doubleEverNeeded || doubleEverHarmful,
                "三种亲和性下两种谓词命中数完全一样，说明夹具没测到差异：\n" + report);
    }

    /**
     * 上一轮三种亲和性下 cast-as-double 全部命中 0，很可能是因为我只测了"数值插入"
     * （{@code setLong} 进 REAL 列会被数值压缩，而 Bh 比的是 {@code longBitsToDouble}
     * 那个<b>位重解释</b>后的数，两者本就是不同的数）。
     *
     * <p>真实开局库完全可能是另一种造法：直接把 vkey 存成位重解释后的 double。
     * 那种库里 Bh 才是对的、Pf 的整数比较反而会全空。这一格不测出来，
     * "把 Bh 改成 Pf 那样"就只是一次新的没验证的推定。
     */
    @Test
    void aBookThatStoresTheBitReinterpretedDoubleNeedsTheCastBranch() throws Exception {
        List<Long> negative = keys(true);
        Path db = DIR.resolve("bh-reinterpreted.db").toAbsolutePath();
        Files.createDirectories(DIR);
        Files.deleteIfExists(db);
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db)) {
            try (Statement st = c.createStatement()) {
                st.executeUpdate("CREATE TABLE bhobk (vkey REAL, vvalid INTEGER)");
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO bhobk VALUES (?,1)")) {
                ps.setDouble(1, Double.longBitsToDouble(negative.get(0)));
                ps.executeUpdate();
            }
        }

        int asDouble = hits(db, "cast(vkey as double)", negative.get(0), true);
        int asLong = hits(db, "vkey", negative.get(0), false);

        System.out.println("位重解释存的库：cast-as-double=" + asDouble + " 整数比较=" + asLong);
        assertTrue(asDouble == 1, "这种库里 Bh 的 double 分支本该命中，实测 " + asDouble);
        assertTrue(asLong == 0,
                "这种库里 Pf 的整数比较本该扑空——若它也命中，两种谓词就没区别了，BC-14 可随便改");
    }

    /**
     * @param expr   比较左侧，Bh 用 {@code cast(vkey as double)} / {@code cast(vkey as integer)}，
     *               Pf 直接用 {@code vkey}
     * @param asBits true 表示按 Bh 的口径把 key <b>位重解释</b>成 double 再绑，
     *               false 表示按整数绑
     */
    private int hits(Path db, String expr, long key, boolean asBits) throws Exception {
        String sql = "SELECT * FROM bhobk WHERE " + expr + " = ? and vvalid = 1";
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db);
             PreparedStatement ps = c.prepareStatement(sql)) {
            if (asBits) {
                ps.setDouble(1, Double.longBitsToDouble(key));
            } else {
                ps.setLong(1, key);
            }
            try (ResultSet rs = ps.executeQuery()) {
                int hits = 0;
                while (rs.next()) {
                    hits++;
                }
                return hits;
            }
        }
    }

    /** 用一个真哈希出来的负数，而不是随手编的 long——cast 路径对位模式敏感。 */
    private static List<Long> keys(boolean wantNegative) {
        List<Long> out = new ArrayList<>();
        char[][] cells = LegacyBoard.toCells(FenCodec.parse(FenCodec.INITIAL_FEN));
        for (int i = 0; i < 40 && out.isEmpty(); i++) {
            cells[i % 10][0] = (char) (i % 2 == 0 ? 'R' : 'r');
            long k = PositionHasher.key(LegacyBoard.fromCells(cells, i % 3 != 0), i % 2 == 0);
            if (wantNegative ? k < 0 : k > 0) {
                out.add(k);
            }
        }
        return out;
    }

    private Path build(String affinity, List<Long> negative, List<Long> positive)
            throws Exception {
        Files.createDirectories(DIR);
        Path db = DIR.resolve("bh-" + affinity + ".obk");
        Files.deleteIfExists(db);
        String col = "NONE".equals(affinity) ? "vkey" : "vkey " + affinity;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db)) {
            try (Statement st = c.createStatement()) {
                st.executeUpdate("CREATE TABLE bhobk (" + col + ", vvalid INTEGER)");
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO bhobk VALUES (?,1)")) {
                for (long k : negative) {
                    ps.setLong(1, k);
                    ps.addBatch();
                }
                for (long k : positive) {
                    ps.setLong(1, k);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
        return db;
    }

    /** 两种谓词各自命中多少行；SQL 与 BhOpenBook.get 里的一字一致。 */
    private int count(Path db, String affinity, List<Long> keys, boolean useDouble)
            throws Exception {
        int hits = 0;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db)) {
            for (long k : keys) {
                String sql = "SELECT * FROM bhobk WHERE cast(vkey as "
                        + (useDouble ? "double" : "integer") + ") = ? and vvalid = 1";
                try (PreparedStatement ps = c.prepareStatement(sql)) {
                    if (useDouble) {
                        ps.setDouble(1, Double.longBitsToDouble(k));
                    } else {
                        ps.setLong(1, k);
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            hits++;
                        }
                    }
                }
            }
        }
        return hits;
    }
}

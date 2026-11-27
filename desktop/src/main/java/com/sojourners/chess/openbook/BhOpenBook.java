package com.sojourners.chess.openbook;

import com.sojourners.chess.model.BookData;
import com.sojourners.chess.core.hash.PositionHasher;
import com.sojourners.chess.core.hash.ZobristTables;
import com.sojourners.chess.core.legacy.LegacyBoard;

import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class BhOpenBook implements OpenBook {

    private Connection connection;

    private String name;

    public BhOpenBook(String bookPath) throws ClassNotFoundException, SQLException {
        Class.forName("org.sqlite.JDBC");
        this.connection = DriverManager.getConnection("jdbc:sqlite:" + bookPath);
        this.name = new File(bookPath).getName();
    }

    @Override
    public List<BookData> get(char[][] board, boolean redGo) {

        long zobrist = PositionHasher.key(LegacyBoard.fromCells(board, redGo), false);
        List<BookData> results = get(zobrist, false);

        zobrist = PositionHasher.key(LegacyBoard.fromCells(board, redGo), true);
        results.addAll(get(zobrist, true));

        return results;
    }

    private List<BookData> get(long zobrist, boolean leftRightSwap) {
        List<BookData> results = new ArrayList<>();

        // 两条分支的语义差别在 Bh 里是实质性的（负 zobrist 走实数比较，会少匹配若干条，
        // 见 BC-14 与 OpenBookBaselineTest.bhAndPfDifferOnWhichRowsComeBack），所以这里
        // 只是把字面量换成绑定参数，一条分支都没合并。
        // 尾随的分号对单条语句没有语义，随参数化一并去掉。
        boolean signed = zobrist < 0;
        String sql = "SELECT * FROM bhobk WHERE cast(vkey as "
                + (signed ? "double" : "integer") + ") = ? and vvalid = 1";

        try (PreparedStatement ps = this.connection.prepareStatement(sql)) {
            if (signed) {
                ps.setDouble(1, Double.longBitsToDouble(zobrist));
            } else {
                ps.setLong(1, zobrist);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BookData bd = new BookData();
                    bd.setScore(rs.getInt("vscore"));
                    bd.setWinNum(rs.getInt("vwin"));
                    bd.setDrawNum(rs.getInt("vdraw"));
                    bd.setLoseNum(rs.getInt("vlost"));
                    bd.setWinRate(OpenBook.winRate(bd.getWinNum(), bd.getDrawNum(),
                            bd.getLoseNum()));
                    bd.setNote(rs.getString("vmemo"));
                    int vmove = rs.getInt("vmove");
                    bd.setMove(ZobristTables.moveFromVmove(vmove, leftRightSwap));

                    bd.setSource(this.name);
                    results.add(bd);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        return results;
    }

    @Override
    public List<BookData> get(String fenCode, boolean onlyFinalPhase) {
        return null;
    }

    @Override
    public void close() {
        try {
            this.connection.close();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}

package com.sojourners.chess.openbook;

import com.sojourners.chess.model.BookData;
import com.sojourners.chess.core.hash.PositionHasher;
import com.sojourners.chess.core.hash.ZobristTables;
import com.sojourners.chess.core.legacy.LegacyBoard;

import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class PfOpenBook implements OpenBook {

    private Connection connection;

    private String name;

    public PfOpenBook(String bookPath) throws ClassNotFoundException, SQLException {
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

        try (PreparedStatement ps = this.connection.prepareStatement(
                "SELECT * FROM pfBook WHERE vkey = ? and vvalid = 1")) {
            ps.setLong(1, zobrist);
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

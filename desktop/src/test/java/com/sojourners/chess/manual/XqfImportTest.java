package com.sojourners.chess.manual;

import com.sojourners.chess.model.ManualRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * XQF 1.0（version = 10，无加密）导入回归。
 * 以前 XQF 只有“能打开不报错”的手测，没有锁住字节布局；这里按格式手工造一个
 * 最小合法文件（标准开局 + 炮二平五 + 马8进7），验证：
 *   - 文件头 GBK 字符串（标题/日期/城市/红黑方）
 *   - 32 个初始棋子位置 -> 标准 FEN
 *   - 8 字节一步的着法解码、轮次与中文着法翻译
 */
class XqfImportTest {

    private static final Charset GBK = Charset.forName("GBK");

    /** 与 XqfChessManualImpl.fillInitialPosition 相同的标准开局布局（XQF 坐标 x*10+y）。 */
    private static final byte[] STANDARD_POS = new byte[]{
            (byte) 0x50, (byte) 0x46, (byte) 0x3C, (byte) 0x32, (byte) 0x28, (byte) 0x1E, (byte) 0x14, (byte) 0x0A,
            (byte) 0x00, (byte) 0x48, (byte) 0x0C, (byte) 0x53, (byte) 0x3F, (byte) 0x2B, (byte) 0x17, (byte) 0x03,
            (byte) 0x09, (byte) 0x13, (byte) 0x1D, (byte) 0x27, (byte) 0x31, (byte) 0x3B, (byte) 0x45, (byte) 0x4F,
            (byte) 0x59, (byte) 0x11, (byte) 0x4D, (byte) 0x06, (byte) 0x1A, (byte) 0x2E, (byte) 0x42, (byte) 0x56
    };

    @Test
    void parsesStandardOpeningFixture(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("opening.xqf");
        Files.write(file, fixture());

        ChessManual cm = new XqfChessManualImpl().openChessManual(file.toFile());
        assertNotNull(cm, "解析结果不能为 null");
        assertEquals("测试棋谱", cm.getName());
        assertEquals("2026.11.02", cm.getDate());
        assertEquals("北京", cm.getCity());
        assertEquals("红方", cm.getRed());
        assertEquals("黑方", cm.getBlack());
        assertEquals("rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1",
                cm.getFenCode(), "32 个棋子位置应还原标准开局");

        ManualRecord head = cm.getHead();
        assertNotNull(head);
        assertEquals(1, head.getList().size(), "第一步应挂在根节点下");
        ManualRecord first = head.getList().get(0);
        assertEquals("h2e2", first.getMove());
        assertEquals(1, first.getList().size(), "第二步应接在第一步之后");
        ManualRecord second = first.getList().get(0);
        assertEquals("h9g7", second.getMove());

        assertFalse(first.getCnMove() == null || first.getCnMove().isEmpty(), "中文着法应已翻译");
        assertTrue(second.getList().isEmpty(), "最后一步不应有后续");
    }

    @Test
    void honoursBlackToMove(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("black.xqf");
        byte[] data = fixture();
        data[50] = 1; // 黑先
        Files.write(file, data);
        ChessManual cm = new XqfChessManualImpl().openChessManual(file.toFile());
        assertNotNull(cm);
        assertTrue(cm.getFenCode().contains(" b - - 0 "), "轮次应读成黑方走: " + cm.getFenCode());
    }

    /** 1024 字节头 + 根记录 + 两步（h2e2 / h9g7）。 */
    private static byte[] fixture() {
        byte[] header = new byte[1024];
        header[0] = 'X';
        header[1] = 'Q';
        header[2] = 10;              // version 10 -> 无加密
        header[50] = 0;              // 红先
        System.arraycopy(STANDARD_POS, 0, header, 16, 32);
        putString(header, 80, "测试棋谱", 128);
        putString(header, 272, "2026.11.02", 16);
        putString(header, 288, "北京", 16);
        putString(header, 304, "红方", 16);
        putString(header, 320, "黑方", 16);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(header);
        // 第 0 步：空着法 + 注释，标志 0xF0 表示有后续
        out.writeBytes(new byte[]{0x18, 0x20, (byte) 0xF0, (byte) 0xFF, 0, 0, 0, 0});
        // 炮二平五 h2e2：XQF(7,2)->(4,2)，+24 / +32
        out.writeBytes(new byte[]{0x60, 0x4A, (byte) 0xF0, 0, 0, 0, 0, 0});
        // 马8进7 h9g7：XQF(7,9)->(6,7)，最后一步标志 0
        out.writeBytes(new byte[]{0x67, 0x63, 0, 0, 0, 0, 0, 0});
        return out.toByteArray();
    }

    private static void putString(byte[] buf, int off, String s, int max) {
        byte[] b = s.getBytes(GBK);
        int n = Math.min(b.length, max - 1);
        buf[off] = (byte) n;
        System.arraycopy(b, 0, buf, off + 1, n);
    }
}

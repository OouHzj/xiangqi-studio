package com.sojourners.chess.persistence;

import com.sojourners.chess.domain.openbook.MoveRule;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 迁移器的真实读写验证。
 *
 * <p>核心问题是<b>枚举</b>：{@code MoveRule}、{@code Engine$AnalysisModel}、
 * {@code ChessBoard$BoardSize} 这些被冻结的名字<em>全都是枚举</em>，
 * 阶段 3 的搬家能不能做，取决于"改了包名的枚举还能不能靠 resolveClass 救回来"。
 * 这一条不靠推理，靠下面的 {@link #renamedEnumIsStillReadable} 实测。
 */
class RemappingObjectInputStreamTest {

    /** 代表"搬家之后的新类"。常量名必须与 MoveRule 一字不差，否则测的就不是改名。 */
    enum MigratedMoveRule {
        BEST_SCORE,
        BEST_WINRATE,
        POSITIVE_RANDOM,
        FULL_RANDOM
    }

    private static final FqnMap RENAMED = new FqnMap(Map.of(
            MoveRule.class.getName(), MigratedMoveRule.class.getName()));

    private static byte[] bytesOf(Object graph) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(buf)) {
            out.writeObject(graph);
        }
        return buf.toByteArray();
    }

    private static Object read(byte[] bytes, FqnMap map) throws Exception {
        try (ObjectInputStream in = new RemappingObjectInputStream(
                new ByteArrayInputStream(bytes), map)) {
            return in.readObject();
        }
    }

    @Test
    void renamedEnumIsStillReadable() throws Exception {
        byte[] old = bytesOf(MoveRule.BEST_SCORE);

        Object back = read(old, RENAMED);

        assertEquals(MigratedMoveRule.BEST_SCORE, back,
                "改包名的枚举救不回来——那阶段 3 就不能搬任何枚举，计划里的 4a/4c 要改");
    }

    @Test
    void unmappedNameStillResolvesTheOldWay() throws Exception {
        assertEquals(MoveRule.FULL_RANDOM, read(bytesOf(MoveRule.FULL_RANDOM), FqnMap.IDENTITY));
    }

    /** 数组元素同样被翻译，且组件类型正确——枚举数组走的是另一条解析分支。 */
    @Test
    void enumArrayComponentIsRemapped() throws Exception {
        MoveRule[] rules = {MoveRule.BEST_SCORE, MoveRule.POSITIVE_RANDOM};

        Object back = read(bytesOf(rules), RENAMED);

        assertTrue(back instanceof MigratedMoveRule[],
                "数组元素没被翻译，实际类型 " + back.getClass().getName());
        assertArrayEquals(new MigratedMoveRule[]{MigratedMoveRule.BEST_SCORE,
                MigratedMoveRule.POSITIVE_RANDOM}, (MigratedMoveRule[]) back);
    }

    /** 映到了一个不存在的类：报错必须说清"用户文件里那个老名字"，而不是新名字。 */
    @Test
    void missingTargetClassReportsTheNameActuallyOnDisk() throws Exception {
        byte[] old = bytesOf(MoveRule.BEST_SCORE);
        FqnMap bogus = new FqnMap(Map.of(MoveRule.class.getName(), "com.example.Nowhere"));

        InvalidClassException thrown = assertThrows(InvalidClassException.class,
                () -> read(old, bogus));

        // InvalidClassException 没有 getter，类名字段就叫 classname。
        assertEquals(MoveRule.class.getName(), thrown.classname,
                "异常应当指向磁盘上的老名字，否则用户环境里没法排查");
    }
}

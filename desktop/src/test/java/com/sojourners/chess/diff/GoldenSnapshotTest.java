package com.sojourners.chess.diff;

import com.sojourners.chess.core.codec.FenCodec;
import com.sojourners.chess.core.hash.PositionHasher;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.rules.MoveGenerator;
import com.sojourners.chess.core.rules.PositionValidator;
import com.sojourners.chess.core.rules.Rules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 阶段 1 的长期回归门禁：把 core 的实现对着 {@code golden.tsv} 比对。
 *
 * <p>该快照是删除旧实现【之前】由旧代码算出来的，所以它能在对照物消失之后
 * 继续充当"行为未变"的证据。覆盖度相比在线差分有下降，见类尾说明。
 */
class GoldenSnapshotTest {

    private static final Path SNAPSHOT = Path.of("src/test/resources/diff/golden.tsv");

    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void coreMatchesThePreDeletionSnapshot() throws IOException {
        List<String> failures = new ArrayList<>();
        int rows = 0;
        int bc9Allowed = 0;
        int jiangTrue = 0;
        int jiangFalse = 0;
        int shaTrue = 0;
        int shaFalse = 0;
        int validTrue = 0;
        int validFalse = 0;
        int emptyTactic = 0;
        int nonEmptyTactic = 0;

        for (String line : Files.readAllLines(SNAPSHOT, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length != 7) {
                fail("快照行字段数不对（应为 7）: " + line);
            }
            rows++;
            boolean snapJiang = Boolean.parseBoolean(c[1]);
            boolean snapSha = Boolean.parseBoolean(c[2]);
            boolean snapValid = Boolean.parseBoolean(c[3]);
            jiangTrue += snapJiang ? 1 : 0;
            jiangFalse += snapJiang ? 0 : 1;
            shaTrue += snapSha ? 1 : 0;
            shaFalse += snapSha ? 0 : 1;
            validTrue += snapValid ? 1 : 0;
            validFalse += snapValid ? 0 : 1;
            emptyTactic += c[6].isEmpty() ? 1 : 0;
            nonEmptyTactic += c[6].isEmpty() ? 0 : 1;

            Position p = FenCodec.parse(c[0]);
            boolean redGo = p.sideToMove() == Side.RED;

            if (snapJiang != Rules.inCheck(p)) {
                failures.add("isJiang " + c[0]);
            }

            boolean coreNoMove = Rules.legalMoves(p).isEmpty();
            if (snapSha != coreNoMove) {
                if (!snapSha && coreNoMove) {
                    bc9Allowed++;                      // BC-9 已批准的单向漏判
                } else {
                    failures.add("isSha " + c[0]);
                }
            }

            if (snapValid != PositionValidator.isLegal(p)) {
                failures.add("validate " + c[0]);
            }
            if (Long.parseLong(c[4]) != PositionHasher.key(p, false)) {
                failures.add("zobrist " + c[0]);
            }
            if (Long.parseLong(c[5]) != PositionHasher.key(p, true)) {
                failures.add("zobristMirrored " + c[0]);
            }
            List<String> expectedMoves = c[6].isEmpty()
                    ? List.of() : List.of(c[6].split(" "));
            if (!expectedMoves.equals(MoveGenerator.pseudoLegalIccs(p))) {
                failures.add("tacticList " + c[0]);
            }
        }

        // 反空转判据：不拍"终局该有几个"这种没根据的阈值，而是要求每个布尔列
        // true 与 false 都出现过、tacticList 非空与为空都出现过。否则整列比对
        // 可能只是在反复确认同一个平凡值。
        assertTrue(rows > 1500, "快照行数异常: " + rows);
        assertTrue(jiangTrue > 30, "isJiang 列几乎没有 true: " + jiangTrue);
        assertTrue(jiangFalse > 1000, "isJiang 列几乎没有 false: " + jiangFalse);
        assertTrue(shaTrue > 0, "isSha 列一次 true 都没有，将死路径没被覆盖");
        assertTrue(shaFalse > 1000, "isSha 列几乎没有 false: " + shaFalse);
        assertTrue(validTrue > 100, "validate 列几乎没有 true: " + validTrue);
        assertTrue(validFalse > 0, "validate 列一次 false 都没有: " + validFalse);
        assertTrue(emptyTactic > 0, "没有一句 tacticList 为空的样本，终局路径没被覆盖");
        assertTrue(nonEmptyTactic > 1000, "tacticList 非空样本过少: " + nonEmptyTactic);
        assertEquals(0, failures.size(),
                "与快照不符（前 10 条）:\n  " + String.join("\n  ", failures.subList(0,
                        Math.min(10, failures.size()))));
        // BC-9 只批准"旧判还有棋、新判已无棋"这一方向；数量应很小且稳定。
        assertTrue(bc9Allowed <= 20,
                "落入 BC-9 的局面数异常偏高: " + bc9Allowed + "，需要重新判读");
        System.out.println("golden 快照比对: " + rows + " 行；isJiang true/false = "
                + jiangTrue + "/" + jiangFalse + "，isSha true/false = " + shaTrue + "/" + shaFalse
                + "，validate true/false = " + validTrue + "/" + validFalse
                + "，tacticList 空/非空 = " + emptyTactic + "/" + nonEmptyTactic
                + "；BC-9 放行 " + bc9Allowed + " 处");
    }

    // 覆盖度说明（相对在线差分 LegacyVsCoreDifferentialTest）：
    // 1. 快照语料 2401 局，少于差分的 37717 局 —— 快照要进版本库，体积有限。
    // 2. 快照不含 90x90 全量形状比对，只有 tacticList 这一个综合产物。
    //    形状分歧若存在，绝大多数会改变 tacticList 因而仍被抓到，但不是全部
    //    （例如只在"某子走到某个当时无子可去的格子"这类边角形状错，可能不出现在
    //    这 2401 局的 tacticList 里）。全量形状对照在删除旧实现后无法再在线执行。
    // 3. MoveShapeTest 的规则单测是第 2 点的补偿，但它覆盖面窄。
}

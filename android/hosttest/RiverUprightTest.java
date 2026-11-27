import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * ③「楚河汉界四字在任何视角下都不翻转」的宿主机回归（源码级不变量）。
 *
 * 做法：读 `android/src/hsh/ou/zz/GameView.java`，抽出 `onDraw` 方法体，断言：
 *   1. 底图是用 `drawBitmap(skin.board, src, dst, ...)` 画的（矩形映射，没有旋转）；
 *   2. `onDraw` 里**没有** `canvas.rotate` / `canvas.setMatrix` / `canvas.concat`（一旦有人加旋转，四字就跟着转）；
 *   3. `onDraw` 里没有用 `Matrix` 字段对底图做变换；
 *   4. 源码里没有用 `drawText` 画「楚河/汉界」（四字是烧进底图的，再画一遍就会随画布旋转）；
 *   5. 翻转只作用于坐标映射：`onDraw` 调用的 `drawPieces` 在类里确实带 `flipped` 分支。
 *
 * 末行：RIVER_UPRIGHT_OK 或 FAILURES n
 */
public class RiverUprightTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    /** 从 src 里截出 `签名` 开始、花括号配对结束的方法体。 */
    static String methodBody(String src, String sig) {
        int i = src.indexOf(sig);
        if (i < 0) return null;
        int open = src.indexOf('{', i);
        if (open < 0) return null;
        int depth = 0;
        for (int k = open; k < src.length(); k++) {
            char c = src.charAt(k);
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return src.substring(open, k + 1);
            }
        }
        return null;
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        Path gv = root.resolve("android/src/hsh/ou/zz/GameView.java");
        check("gameview-exists", Files.isRegularFile(gv), gv.toString());
        if (!Files.isRegularFile(gv)) { System.out.println("FAILURES " + fails); System.exit(1); }

        String src = new String(Files.readAllBytes(gv), StandardCharsets.UTF_8);
        String onDraw = methodBody(src, "protected void onDraw(Canvas canvas)");
        check("ondraw-found", onDraw != null, "onDraw 方法没找到");
        if (onDraw == null) { System.out.println("FAILURES " + fails); System.exit(1); }

        check("board-drawn-as-bitmap",
                onDraw.contains("drawBitmap(skin.board") || onDraw.contains("drawBitmap(skin.board,"),
                "底图不是用 drawBitmap 直接画的");

        int rot = count(onDraw, "canvas.rotate") + count(onDraw, "canvas.setMatrix") + count(onDraw, "canvas.concat");
        check("no-canvas-rotation", rot == 0, "onDraw 里出现旋转/矩阵变换 " + rot + " 次");

        check("no-matrix-on-board", !onDraw.contains("matrix.setRotate") && !onDraw.contains("postRotate"),
                "onDraw 里对底图做了矩阵旋转");

        boolean drawsRiverText = (src.contains("drawText(\"楚河") || src.contains("drawText(\"汉界")
                || src.contains("drawText(\"楚 河") || src.contains("drawText(\"汉 界"));
        check("river-text-not-redrawn", !drawsRiverText, "有人用 drawText 又画了一遍楚河汉界（会随画布旋转）");

        // 翻转只应作用于坐标映射（pointX/pointY），不应碰底图。
        String px = methodBody(src, "public float pointX(int idx)");
        String py = methodBody(src, "public float pointY(int idx)");
        check("flip-in-pointX", px != null && px.contains("flipped") && px.contains("8 - f"),
                "pointX 没有 flipped 的对称映射");
        check("flip-in-pointY", py != null && py.contains("flipped") && py.contains("9 - r"),
                "pointY 没有 flipped 的对称映射");
        String drawPieces = methodBody(src, "private void drawPieces(Canvas canvas)");
        check("drawPieces-exists", drawPieces != null, "drawPieces 方法没找到");

        check("river-comment-documented", src.contains("楚河汉界"), "源码里没有关于楚河汉界的说明注释");

        System.out.println(fails == 0 ? "RIVER_UPRIGHT_OK" : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }

    static int count(String hay, String needle) {
        int n = 0, i = 0;
        while ((i = hay.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }
}

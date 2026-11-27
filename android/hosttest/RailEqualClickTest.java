import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * ⑤「导轨图标与文字同等可点」的宿主机回归（源码级不变量）。
 *
 * 背景：导轨每一项 = 一个 20dp 图标 + 一行文字，两者都在同一个 `LinearLayout cell` 里。
 * 只要 icch 自己可点（或文字自己挂监听），点图标和点文字就会走不同路径 —— 这就是"不同等"。
 *
 * 断言（读 MainActivity.java）：
 *   1. 导轨循环里 `ic.setClickable(false)` —— 图标不吞触摸；
 *   2. 同一个 `cell` 上挂 `setOnClickListener` —— 点图标/点文字/点空白都走这一个回调；
 *   3. `cell.addView(ic` 与 `cell.addView(item` —— 图标与文字确实在同一容器；
 *   4. 那个 `item`（文字）自己**没有** `setOnClickListener`；
 *   5. 工具栏图标统一走 `icon(...)`/`iconVec(...)` 工厂（保证"图标按钮"只有一个建法，不会漏挂监听）。
 *
 * 末行：RAIL_EQUAL_CLICK_OK 或 FAILURES n
 */
public class RailEqualClickTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static String slice(String src, String from, String to) {
        int i = src.indexOf(from);
        if (i < 0) return null;
        int j = src.indexOf(to, i);
        if (j < 0) return null;
        return src.substring(i, j + to.length());
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        Path ma = root.resolve("android/src/hsh/ou/zz/MainActivity.java");
        check("mainactivity-exists", Files.isRegularFile(ma), ma.toString());
        if (!Files.isRegularFile(ma)) { System.out.println("FAILURES " + fails); System.exit(1); }

        String src = new String(Files.readAllBytes(ma), StandardCharsets.UTF_8);

        String rail = slice(src, "final int[] RAIL_TABS", "railItems.add(item);");
        check("rail-loop-found", rail != null, "没找到导轨循环（RAIL_TABS … railItems.add）");
        if (rail == null) { System.out.println("FAILURES " + fails); System.exit(1); }

        check("icon-not-clickable", rail.contains("ic.setClickable(false)"),
                "导轨图标没有 setClickable(false)，会自己吞掉点击");
        check("cell-has-listener", rail.contains("cell.setOnClickListener"),
                "cell 上没有点击监听（图标与文字就没有共同回调）");
        check("icon-in-cell", rail.contains("cell.addView(ic"),
                "图标没有加到 cell 里");
        check("text-in-cell", rail.contains("cell.addView(item"),
                "文字没有加到 cell 里");
        check("text-no-own-listener", !rail.contains("item.setOnClickListener"),
                "文字自己挂了监听，点文字与点图标会走不同路径");

        check("toolbar-factory-icon", src.contains("private Icons.Button icon("),
                "没有统一的 icon(...) 工厂");
        check("toolbar-factory-iconVec", src.contains("private Icons.Button iconVec("),
                "没有统一的 iconVec(...) 工厂");

        System.out.println(fails == 0 ? "RAIL_EQUAL_CLICK_OK" : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}

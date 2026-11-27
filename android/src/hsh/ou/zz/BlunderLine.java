package hsh.ou.zz;

import java.util.Locale;

/**
 * 报告里失误行的排版（纯逻辑，宿主机可测）。
 *
 * <p>中文着法 4 字与 5 字混排、手数 3 与 12 混排时，掉分那一列会变成锯齿。
 * 这里把"手数"和"着法"都定宽，保证 `掉 X.XX` 在视觉上对齐。
 */
public final class BlunderLine {

    private BlunderLine() {
    }

    /** 没有失误时的统一文案（报告与自检共用一处，避免两处写法漂移）。 */
    public static String empty() {
        return "  没发现明显失误（或评分不足）";
    }

    /** `  第 3  步 炮二平五  掉 6.10` */
    public static String format(int ply, String san, int dropCp) {
        String name = san == null ? "" : san;
        // 6 个字符宽：中文着法最长 5 字（如「傌二进三」是 4 字，「前傌进三」5 字）
        if (name.length() < 6) {
            StringBuilder sb = new StringBuilder(name);
            while (sb.length() < 6) sb.append(' ');
            name = sb.toString();
        }
        // 掉分也定宽（%5.2f）：6.10 与 12.34 位数不同，不对齐就会错位
        return String.format(Locale.US, "  第 %-2d 步 %s  掉 %5.2f", ply, name, dropCp / 100f);
    }
}

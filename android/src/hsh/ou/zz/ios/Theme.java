package hsh.ou.zz.ios;

import android.content.res.Configuration;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.View;

/** iOS 系统色板与排版尺度。数值取自 UIKit 的 systemColor / preferredFont 对照表，
 *  暗色分支用 UIKit 的 elevated 层级而不是简单反色。 */
public final class Theme {
    public static boolean dark;

    // 背景层级
    public static int systemGroupedBackground() { return dark ? 0xFF000000 : 0xFFFFFFFF; }   // 第 1051 轮：对齐 Pro 面板白
    public static int secondaryGroupedBackground() { return dark ? 0xFF1C1C1E : 0xFFFFFFFF; }
    public static int card() { return dark ? 0xFF1C1C1E : 0xFFFFFFFF; }
    public static int cardPressed() { return dark ? 0xFF2C2C2E : 0xFFE5E5EA; }
    public static int chrome() { return dark ? 0xE61C1C1E : 0xF2F9F9FB; }

    // 文字
    public static int label() { return dark ? 0xFFFFFFFF : 0xFF1C1C1E; }
    public static int secondaryLabel() { return dark ? 0xE6EBEBF5 : 0x993C3C43; }
    public static int tertiaryLabel() { return dark ? 0x99EBEBF5 : 0x4B3C3C43; }
    public static int separator() { return dark ? 0x39545458 : 0x39C6C6C8; }

    // 强调色
    public static int tint() { return dark ? 0xFF0A84FF : 0xFF04706F; }   // 第 1051 轮：Pro 青绿 #04706F
    public static int accent() { return dark ? 0xFF0CC7B4 : 0xFF04706F; }   // 第 1051 轮
    public static int red() { return dark ? 0xFFFF453A : 0xFFFF3B30; }
    public static int orange() { return dark ? 0xFFFF9F0A : 0xFFFF9500; }
    public static int green() { return dark ? 0xFF32D74B : 0xFF34C759; }

    // 棋盘上的语义色
    /** Pro 左栏选中底色（截图取众数 #D4EEEE）。 */
    /** Pro 引擎胶囊底色（截图取 #F1F7F7）。 */
    public static int proPillFill() { return dark ? 0xFF1B2B2E : 0xFFF1F7F7; }

    public static int proRailSelected() { return dark ? 0xFF14343A : 0xFFD4EEEE; }

    /** Pro 胜率气泡底色（截图取众数 #EBF7F7）。 */
    public static int proPill() { return dark ? 0xFF11282C : 0xFFEBF7F7; }

    /** Pro 工具栏活动项下划线（截图取 #EC7A9D）。 */
    public static int proUnderline() { return 0xFFEC7A9D; }

    /** Pro 棋盘木色 / 河界字色（截图取众数）。 */
    public static int proWood() { return 0xFFEFD6A6; }

    public static int proRiverText() { return 0xFF8B6541; }

    public static int moveArrow() { return dark ? 0xFFFFD60A : 0xFFFFB300; }
    public static int checkMark() { return red(); }

    // 尺度（pt -> dp 同值）
    public static final float FONT_LARGE_TITLE = 34f;
    public static final float FONT_TITLE1 = 28f;
    public static final float FONT_TITLE2 = 22f;
    public static final float FONT_TITLE3 = 20f;
    public static final float FONT_HEADLINE = 17f;
    public static final float FONT_BODY = 17f;
    public static final float FONT_CALLOUT = 16f;
    public static final float FONT_SUBHEAD = 15f;
    public static final float FONT_FOOTNOTE = 13f;
    public static final float FONT_CAPTION = 12f;

    public static final float RADIUS_CARD = 10f;
    public static final float RADIUS_SHEET = 12f;
    public static final float RADIUS_BUTTON = 12f;
    public static final float RADIUS_PILL = 18f;

    public static final float GUTTER = 14f;   // 参考 paddingStart≈10–14dp（第 542 轮）
    public static final float ROW_HEIGHT = 40f;  // 参考节点行 4+4 padding + 单行文本 ≈40dp（第 542 轮）

    public static float sp(View anchor, float pt) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, pt,
                anchor.getResources().getDisplayMetrics());
    }

    public static float dp(View anchor, float pt) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, pt,
                anchor.getResources().getDisplayMetrics());
    }

    public static float dp(android.content.Context c, float pt) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, pt,
                c.getResources().getDisplayMetrics());
    }

    public static float sp(android.content.Context c, float pt) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, pt,
                c.getResources().getDisplayMetrics());
    }

    public static void syncFrom(android.content.Context c) {
        int m = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        dark = m == Configuration.UI_MODE_NIGHT_YES;
    }

    /** 把 #RRGGBB 与 alpha(0..1) 合成。 */
    public static int alpha(int color, float a) {
        int al = Math.round(Math.max(0f, Math.min(1f, a)) * 255f);
        return (color & 0x00FFFFFF) | (al << 24);
    }

    public static int blend(int dst, int src, float t) {
        int sa = Color.alpha(src), sr = Color.red(src), sg = Color.green(src), sb = Color.blue(src);
        float w = sa / 255f * t;
        return Color.argb(
                Math.round(Color.alpha(dst) * (1 - w) + 255 * w),
                Math.round(Color.red(dst) * (1 - w) + sr * w),
                Math.round(Color.green(dst) * (1 - w) + sg * w),
                Math.round(Color.blue(dst) * (1 - w) + sb * w));
    }

    private Theme() {}
}

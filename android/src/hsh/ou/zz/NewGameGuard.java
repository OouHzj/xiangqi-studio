package hsh.ou.zz;

/**
 * 「新局」要不要先确认（纯逻辑，宿主机可测）。
 *
 * <p>空局直接新开最顺手；但一旦有走子、变着或注释，误触就会把它们全清掉——
 * 这种不可撤销的操作必须问一句。
 */
public final class NewGameGuard {

    private NewGameGuard() {
    }

    /**
     * @param plies    当前主变走了几手
     * @param variants 根节点下的分支数（含主变），>1 说明有变着
     */
    public static boolean shouldConfirm(int plies, int variants) {
        return plies > 0 || variants > 1;
    }

    public static String text(int plies, int variants) {
        StringBuilder sb = new StringBuilder("当前棋谱");
        if (plies > 0) sb.append(" ").append(plies).append(" 手");
        if (variants > 1) sb.append(plies > 0 ? "、" : " ").append(variants).append(" 条分支");
        sb.append("将被清空，继续吗？");
        return sb.toString();
    }
}

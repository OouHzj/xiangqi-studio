package hsh.ou.zz;

/**
 * 状态栏文案（纯逻辑，宿主机可测）。
 *
 * <p>抽出来的原因很实际：真机上发现"载入自定义 FEN 之后状态栏还写着『开局库（可续 10 手）』"
 * —— 因为开局库只按着法路径匹配，路径为空就被当成在谱。文案这种东西散在 Activity 里，
 * 错了也没人拦得住；收成一个函数就能写断言。
 */
public final class StatusLine {

    private StatusLine() {
    }

    /**
     * @param ply        当前手数
     * @param redToMove  轮到谁走
     * @param inCheck    走子方是否被将军
     * @param repetitions 当前局面重复次数（≥3 时提示）
     * @param bookTag    开局库/脱谱标签，含前导 " · "；由调用方决定是否适用
     * @param progress   无进展提示（如 " · 42 回合无吃子"），可空
     */
    /**
     * 开局库标签：关掉时明确说"已关闭"，自定义局面说"自定义"，否则按在谱/脱谱给。
     *
     * <p>抽出来的原因：这段判断原来埋在 `refreshStatus` 里，`bookOn` 改了却没生效——
     * 用户关掉开局库，状态栏还写着"开局库（可续 10 手）"。
     */
    public static String bookTagFor(boolean bookOn, boolean applicable, boolean inBook, int kids) {
        if (!bookOn) return " · 开局库已关闭";
        if (!applicable) return customPositionTag();
        if (!inBook) return " · 已脱谱";
        return kids > 0 ? " · 开局库（可续 " + kids + " 手）" : " · 开局库末段";
    }
    public static String describe(int ply, boolean redToMove, boolean inCheck, int repetitions,
                                  String bookTag, String progress) {
        StringBuilder sb = new StringBuilder();
        sb.append("第 ").append(Math.max(0, ply)).append(" 步 · ")
                .append(redToMove ? "红方走" : "黑方走");
        if (inCheck) sb.append(" · 被将军");
        if (repetitions >= 3) sb.append(" · 三次重复");
        if (bookTag != null && !bookTag.isEmpty()) sb.append(bookTag);
        if (progress != null && !progress.isEmpty()) sb.append(progress);
        return sb.toString();
    }

    /**
     * 分析面板没有候选时的说明文字。
     *
     * @param over 终局结论（"红方胜" 之类）；空 = 还能走
     */
    public static String idleText(String over) {
        if (over != null && !over.trim().isEmpty()) return "对局已结束 · " + over.trim();
        return "未开始分析 · 点顶部「连续分析」 · 点标题复制 FEN";
    }

    /** 自定义局面（不是标准开局）时开局库不适用，统一用这个标签。 */
    public static String customPositionTag() {
        return " · 自定义局面";
    }

    /** 这份根局面能不能用开局库判断"在谱/脱谱"。 */
    private static final String STANDARD_FEN = new Board().fen();

    public static boolean bookApplicable(String rootFen) {
        if (rootFen == null) return false;
        return rootFen.trim().equals(STANDARD_FEN);
    }
}

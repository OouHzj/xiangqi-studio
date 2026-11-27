package hsh.ou.zz;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosDecision;
import com.xiangqi.studio.shared.chaos.ChaosProfile;
import com.xiangqi.studio.shared.chaos.ChaosStats;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import hsh.ou.zz.ios.Kit;
import hsh.ou.zz.ios.Segmented;
import hsh.ou.zz.ios.Theme;

/** 五个下方面板：分析、开局库、导航、编辑、连线。都用最朴素的 LinearLayout + 自绘行，
 *  不依赖 RecyclerView（没有 support 库可用）。 */
public final class Panels {

    private Panels() {}

    /** 分析：引擎多线，每行 序号 / 中文着法 / 深度 / 分数。 */
    public static final class Analyse {
        public final ScrollView view;
        private final LinearLayout body;
        private final TextView head;
        private final hsh.ou.zz.Bars.Curve curve;

        /** 评分曲线：由 MainActivity 按整局历史喂进来。 */
        public void setCurve(int[] values, int highlight, int blunder) {
            curve.setSeries(values, highlight, blunder);
        }

        public void setOnCurvePick(hsh.ou.zz.Bars.Curve.OnPick p) {
            curve.setOnPick(p);
        }

        /** 常驻的「复制首选主变」入口：show() 每帧清空 body，所以只在构造时建一次。 */
        private final TextView copyLink;
        private Engine.Line copyTarget;
        private final TextView reportLink;
        /** 第 1254 轮：没有分析结果时显示的「开始分析」按钮。 */
        private final TextView startBtn;

        public Analyse(Context c) {
            body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            head = new TextView(c);
            head.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            head.setTextColor(Theme.secondaryLabel());
            head.setOnClickListener(x -> onCopyFen.run());   // 点标题：复制当前局面 FEN

            copyLink = new TextView(c);
            copyLink.setText("复制首选主变");
            copyLink.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            copyLink.setTextColor(Theme.tint());
            copyLink.setGravity(Gravity.CENTER_VERTICAL);
            // 旁边再放一个「复盘报告」：看完候选想总结时，不必去「更多」里翻
            reportLink = new TextView(c);
            reportLink.setText("复盘报告");
            reportLink.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            reportLink.setTextColor(Theme.tint());
            reportLink.setGravity(Gravity.CENTER_VERTICAL);
            reportLink.setPadding((int) Theme.dp(c, 16f), 0, 0, 0);
            reportLink.setOnClickListener(x -> onReport.run());
            copyLink.setOnClickListener(x -> {
                if (copyTarget != null) onCopyPv.accept(copyTarget);
            });
            int p = (int) Theme.dp(c, 12f);
            head.setPadding(p, p, p, p / 2);
            head.setOnLongClickListener(v -> {
                onHeadLong.run();
                return true;
            });
            body.addView(head, lp(-1, -2));
            // 首次启动的一次性引导（用偏好记标志，之后不再出现）
            intro = new TextView(c);
            intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            intro.setTextColor(Theme.tint());
            intro.setPadding(p, 0, p, p / 2);
            intro.setVisibility(View.GONE);
            body.addView(intro, lp(-1, -2));
            // 一行常驻提示：候选行可点（很多人不知道点了能看到整条主变）
            TextView hint = new TextView(c);
            hint.setText("点候选行看整条主变");
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            hint.setTextColor(Theme.secondaryLabel());
            hint.setPadding(p, 0, p, p / 2);
            body.addView(hint, lp(-1, -2));
            curve = new hsh.ou.zz.Bars.Curve(c);
            body.addView(curve, lp(-1, (int) Theme.dp(c, 54f)));
            // 第 1254 轮（照 xiangqiai 引擎页中间的「开始分析」）：没结果时给一颗明确按钮，
            // 用户不必去顶栏找放大镜。有结果后自动收起，把空间留给候选行。
            startBtn = new TextView(c);
            startBtn.setText("开始分析");
            startBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CALLOUT);
            startBtn.setTextColor(0xFFFFFFFF);
            startBtn.setGravity(Gravity.CENTER);
            startBtn.setBackgroundColor(Theme.tint());
            startBtn.setOnClickListener(x -> onToggle.run());
            LinearLayout.LayoutParams sbp = lp(-1, (int) Theme.dp(c, 40f));
            sbp.leftMargin = p;
            sbp.rightMargin = p;
            sbp.topMargin = p / 2;
            body.addView(startBtn, sbp);
            view = new ScrollView(c);
            view.addView(body, lp(-1, -2));
            view.setBackgroundColor(Theme.card());
        }

        private String tag = "";

        /** 长按标题行 → 看评估拆解（物质/位置/仕相）；由 MainActivity 注入。 */
        private Runnable onHeadLong = () -> { };

        public void setOnHeadLong(Runnable r) {
            onHeadLong = r == null ? (() -> { }) : r;
        }

        /** 点某一条候选 → 看完整主变（由 MainActivity 注入）。 */
        private java.util.function.Consumer<Engine.Line> onPick = l -> { };
        private java.util.function.Consumer<Engine.Line> onCopyPv = l -> { };
        /** 面板底部「复盘报告」入口；由 MainActivity 注入。 */
        private Runnable onReport = () -> { };

        public void setOnReport(Runnable r) {
            onReport = r == null ? (() -> { }) : r;
        }

        /** 第 1254 轮：「开始分析」按钮 → 切换连续分析；由 MainActivity 注入。 */
        private Runnable onToggle = () -> { };

        public void setOnToggle(Runnable r) {
            onToggle = r == null ? (() -> { }) : r;
        }

        /** 点标题复制当前 FEN；由 MainActivity 注入。 */
        private Runnable onCopyFen = () -> { };

        public void setOnCopyFen(Runnable r) {
            onCopyFen = r == null ? (() -> { }) : r;
        }

        public void setOnCopyPv(java.util.function.Consumer<Engine.Line> c) {
            onCopyPv = c == null ? (l -> { }) : c;
        }

        public void setOnPick(java.util.function.Consumer<Engine.Line> c) {
            onPick = c == null ? (l -> { }) : c;
        }

        /** 状态栏里标明现在跑的是哪个引擎（皮卡鱼 / 内置 Java）。 */
        public void tag(String t) {
            tag = t == null ? "" : t;
            repaint();
        }

        private List<Engine.Line> lastShown = new java.util.ArrayList<>();

        private void repaint() {
            // A pending engine frame will read the latest labels and rates when it is painted.
            // Reoffering the previous frame here can erase a whole fast search.
            if (!coalescer.hasPending()) show(lastShown, lastTree);
        }

        private GameTree lastTree;

        /**
         * 上一帧的内容签名。引擎每次 info 都会回调，一秒好几次；内容没变还重建一遍
         * 三行 TextView（外加曲线数组）纯属浪费——真机上 26 手棋的 Java 堆能涨到 20MB。
         */
        private long lastPaintMs = 0;

        /** 首次启动的引导行；之后由 MainActivity 隐藏。 */
        private TextView intro;

        public void showIntro(String text) {
            intro.setText(text);
            intro.setVisibility(View.VISIBLE);
        }

        public void hideIntro() {
            intro.setVisibility(View.GONE);
        }

        /**
         * 库内且处于前 5 步：按 Pro 的口径不计分（脱库即计分）。
         *
         * <p>第 1256 轮（真机 bug）：原来把结果缓存在 `suppressScore` 里，只在"值变了"时才重画。
         * 实测走到第 6 手仍显示「库内前 5 步不计分」且分数全 `—` —— 因为第 6 手的 refreshStatus
         * 没被调用，缓存一直停在 true。改成只记"是否在谱"，**每次 paint 按当前手数实时判定**。
         */
        private boolean inBookFlag;
        private String suppressHint = "";

        public void bookState(boolean inBook, int plies) {
            boolean changed = inBook != inBookFlag;
            inBookFlag = inBook;
            suppressHint = (inBook && plies <= 5) ? "库内前 5 步不计分" : "";
            if (changed) repaint();
        }

        public float cpPerPt = 100f;
        /** 第 1056 轮：true 时按 centipawn 整数显示（对齐 Pro 的 0 / -73 / -76）。 */
        public boolean showCp = true;   // 每条候选显示的刻度（皮卡鱼 500，Java 100；第 675 轮）

        public void show(List<Engine.Line> lines, GameTree tree) {
            if (tree == null) return;
            // 引擎一秒能吐好几次 info；这里最多每 120ms 重建一次候选行。
            // 局面一变（换节点）立刻重画，不受限流影响。
            // 节流必须"合并"而不是"丢弃"：开局局面 0.1 秒就能跑完深度 8，24 条 info 全挤在一个窗口里，
            // 直接丢会把整段搜索吞掉（面板永远停在深度 1）。所以窗口内只**记下最新一帧**，
            // 到点补画一次（trailing flush），既不丢结果又能把重画次数压到每秒 ≈8 次。
            long now = System.currentTimeMillis();
            // 换节点必须立刻画（用户刚走了一步，不能等窗口）
            if (tree.cur != lastPaintedNode) {
                uiHandler.removeCallbacks(flushTask);
                coalescer.poll(now);
                lastPaintedNode = tree.cur;
                paint(lines, tree);
                return;
            }
            if (coalescer.offer(lines, now)) {
                lastPaintedNode = tree.cur;
                paint(lines, tree);
                return;
            }
            pendingTree = tree;
            if (coalescer.needsFlush()) {
                uiHandler.postDelayed(flushTask, coalescer.flushDelayMs(now) + 1);
            }
        }

        /** 窗口结束补画最新一帧（合并过的那一帧，绝不丢）。 */
        private void flushPending() {
            java.util.List<Engine.Line> lines = coalescer.poll(System.currentTimeMillis());
            if (lines != null) paint(lines, pendingTree);
        }

        private void paint(List<Engine.Line> lines, GameTree tree) {
            if (tree == null) return;
            // 保留原始输入，重画时只从本局面的引擎行重建候选。
            lastShown = new ArrayList<>(lines);
            lines = Cand.rankedMoves(lines);
            final int inCount = lines.size();
            // 第 823 轮：④ 的兜底——引擎只给 2 条互异首着时，用合法着法补到 3 条（depth=0，界面显示「—」）
            if (lines.size() < 3 && tree != null && tree.board != null) {
                java.util.List<Engine.Line> padded = new java.util.ArrayList<>(lines);
                java.util.Set<String> seen = new java.util.HashSet<>();
                for (Engine.Line l : padded) if (l.pv != null && !l.pv.isEmpty()) seen.add(l.pv.get(0));
                for (int packed : tree.board.legalMoves()) {
                    if (padded.size() >= 3) break;
                    String u = Notation.packedToUci(packed);
                    if (u == null || !seen.add(u)) continue;
                    Engine.Line pad = new Engine.Line();
                    pad.depth = 0;
                    pad.score = 0;
                    pad.pv = new java.util.ArrayList<>();
                    pad.pv.add(u);
                    padded.add(pad);
                }
                lines = padded;
            }
            if (Engine.TRACE) android.util.Log.d("XQ", "paint lines=" + lines.size()
                    + " depth=" + (lines.isEmpty() ? -1 : lines.get(0).depth));
            lastPaintMs = System.currentTimeMillis();
            lastPaintedNode = tree.cur;
            // 第 1254 轮：有真实分析结果（深度>0）就把「开始分析」收起
            if (startBtn != null) {
                boolean hasResult = !lines.isEmpty() && lines.get(0).depth > 0;
                startBtn.setVisibility(hasResult ? View.GONE : View.VISIBLE);
            }
            lastTree = tree;
            // 候选行**复用**：不再每次 remove + new，只改文字/可见性（减少 GC 压力）
            Engine.Line top = inCount == 0 ? null : lines.get(0);
            String suffix = tag.isEmpty() ? "" : " · " + tag;
            // 分数统一成红方视角：候选行、单手小结、复盘报告三处数字必须同号同义
            final int sign = tree.board.redToMove ? 1 : -1;
            // 第 1256 轮：实时判定，不再用可能过期的缓存
            final boolean suppressScore = inBookFlag && tree != null && tree.plies() <= 5;
            String sup = suppressScore ? " · 库内前 5 步不计分" : "";
            // 标题只留"深度 / 线数 / 视角"：knps、选择性、置换收进长按标题的弹层（第 609 轮）
            head.setText(top == null ? StatusLine.idleText(GameState.over(tree.board, tree.repetitionCount())) + suffix
                    : String.format("深度 %d · %d 线%s · 红方视角", top.depth, inCount, suffix)
                      + Cand.tieLabel(lines) + sup);
            if (top != null) {
                head.setContentDescription(String.format(
                        "深度 %d · 选择性 %d · %.0f knps · %d 线 · 置换 %d%%",
                        top.depth, top.seldepth, top.nps / 1000f, inCount,
                        Math.max(0, top.ttPercent)));
            } else {
                head.setContentDescription(null);
            }
            // 第 1057 轮：胜率来自训练库（uci -> 胜率%），库外局面没有统计就给「—」
            // 第 1057 轮：首次绘制时插一行表头（招法 / 胜率 / 分数），与 Pro 一致
            if (!headAdded) {
                headAdded = true;
                body.addView(tableHead(view.getContext()),
                        lp(-1, (int) Theme.dp(view.getContext(), 28f)));
            }
            java.util.List<String> rates = new java.util.ArrayList<>();
            java.util.List<String> texts = new java.util.ArrayList<>();
            for (Engine.Line l : lines) {
                String u = (l.pv == null || l.pv.isEmpty()) ? null : l.pv.get(0);
                Float rt = u == null ? null : rateOf(u);
                if (rt != null) {
                    // 库内：真实统计
                    rates.add(String.format(java.util.Locale.US, "%.1f%%", rt));
                } else if (!l.mate && l.depth > 0 && u != null && Math.abs(l.score) < 9000) {
                    // 第 1138 轮：库外没有统计时，用引擎 cp 折算「期望得分」——Pro 库外一律 0.0%（用户指出是 bug），
                    // 我们给估算值并用「≈」标明这是估算而非实战统计。
                    int cpRed = l.score * sign;
                    double p = 100.0 / (1.0 + Math.pow(10, -cpRed / 400.0));
                    rates.add(String.format(java.util.Locale.US, "≈%.0f%%", p));
                } else {
                    rates.add("—");
                }
                if (l.mate) {
                    int steps = Math.abs(l.score);
                    texts.add((l.score * sign > 0 ? "+" : "-") + steps + "步杀");
                } else {
                    int cp = l.score * sign;
                    if (showCp) {
                        // Pro 的口径：直接给 cp 整数（0 / -73 / -76），正数也带 + 号
                        texts.add((cp > 0 ? "+" : "") + cp);
                    } else {
                        texts.add((cp >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", cp / cpPerPt));
                    }
                }
            }
            // 每条候选都是从同一个根局面出发的，绝不能把前几条的着法串起来当局面
            Board root = tree.board;
            for (int i = 0; i < lines.size(); i++) {
                Engine.Line l = lines.get(i);
                String uci = l.pv.isEmpty() ? "" : l.pv.get(0);
                int packed = Notation.uciToPacked(uci);
                String san = packed > 0 ? Notation.san(root, packed / 90, packed % 90) : uci;
                CandRow tv;
                if (i < rowViews.size()) {
                    tv = rowViews.get(i);
                } else {
                    tv = new CandRow(view.getContext());
                    rowViews.add(tv);
                    // 候选行高 34dp（Pro 约 32dp，留 2dp 给字号）
                    body.addView(tv, lp(-1, (int) Theme.dp(view.getContext(), 34f)));
                }
                // 第一行是引擎首选：前面加个星，扫一眼就知道推荐哪步
                tv.ordinal = i;
                String name = i == 0 && top != null ? "★ " + san : san;
                String sc = (suppressScore || l.depth == 0) ? "—" : texts.get(i);
                tv.set(name, rates.get(i), sc);
                tv.setVisibility(View.VISIBLE);
                Engine.Line picked = l;
                tv.setOnClickListener(v -> onPick.accept(picked));
                // 长按复制已移除：adb 注入的长按在真机上验不了（第 251/259 轮都失败），
                // 留一个验证不了的入口不如只保留面板上那颗明确的「复制首选主变」。
            }
            for (int i = lines.size(); i < rowViews.size(); i++) {
                rowViews.get(i).setVisibility(View.GONE);
            }
            // 复制入口常驻（构造时建好），每帧只更新可见性与目标
            copyTarget = top;
            copyLink.setVisibility(copyTarget == null ? View.GONE : View.VISIBLE);
            // 只在第一次挂上去：重复 addView 已挂的视图会抛
            // IllegalStateException("The specified child already has a parent")，把整个 App 崩掉
            if (copyLink.getParent() == null) {
                if (reportLink.getParent() == null) {
                body.addView(reportLink, body.getChildCount(),
                        lp(-1, (int) Theme.dp(view.getContext(), 32f)));
            }
            body.addView(copyLink, body.getChildCount(),
                        lp(-1, (int) Theme.dp(view.getContext(), 32f)));
            }
        }

        /** 复用的候选行（下标 = 候选序号）。 */
        private final List<CandRow> rowViews = new ArrayList<>();
        /** 库内胜率（uci -> %），由 Activity 在换局面时灌入；没有就是库外局面。 */
        public java.util.Map<String, Float> rates = java.util.Collections.emptyMap();
        private boolean headAdded;

        private Float rateOf(String uci) {
            Float f = rates.get(uci);
            return f;
        }
        /** 节流窗口内攒下的最新一帧（到点补画）。 */
        private final Runnable flushTask = this::flushPending;
        private GameTree pendingTree;
        private final FrameCoalescer<java.util.List<Engine.Line>> coalescer = new FrameCoalescer<>(120);
        private final android.os.Handler uiHandler =
                new android.os.Handler(android.os.Looper.getMainLooper());

        /** 上一帧画的是哪个节点：换局面必须立刻重画，不能等限流窗口。 */
        private GameTree.Node lastPaintedNode;

    }

    /** 开局库：招法 / 胜率 / 分数。 */
    public static final class Book {
        public final View view;
        private final LinearLayout body;
        private final TextView tip;
        private TextView rateHeader;
        private TextView scoreHeader;
        private int orderMode;
        private boolean sortByDelta;
        private java.util.function.IntConsumer onOrder = mode -> { };

        public void onOrder(java.util.function.IntConsumer callback) {
            onOrder = callback;
        }

        public void setOrder(int mode, boolean byDelta) {
            orderMode = mode;
            sortByDelta = byDelta;
            rateHeader.setText(!byDelta && mode == BookCompare.WIN_RATE ? "胜率 ↓" : "胜率");
            scoreHeader.setText(!byDelta && mode == BookCompare.SCORE ? "分数 ↓" : "分数");
        }
        /** 点某一行就把那一手走到棋盘上；由 MainActivity 注入。 */
        private java.util.function.Consumer<OpeningBook.Entry> onPick = e -> { };

        public void onPick(java.util.function.Consumer<OpeningBook.Entry> c) {
            onPick = c == null ? (e -> { }) : c;
        }

        /** 「跳到离谱那一手」：由 MainActivity 注入，参数是第几手（1 起）。 */
        private java.util.function.IntConsumer onJumpToPly = n -> { };

        public void onJumpToPly(java.util.function.IntConsumer c) {
            onJumpToPly = c == null ? (n -> { }) : c;
        }

        /** 脱谱时给一行"跳到离谱处"，省得用户自己数第几手。 */
        /** 胜率胶囊：淡青底 + 圆角 + 青字，照参考实现的表格样式。 */
        TextView pill(android.content.Context c, String text) {
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
            t.setTextColor(0xFF00786C);
            t.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0x1F00B8A3);
            g.setCornerRadius(Theme.dp(c, 12f));
            t.setBackground(g);
            t.setPadding((int) Theme.dp(c, 10f), (int) Theme.dp(c, 2f),
                    (int) Theme.dp(c, 10f), (int) Theme.dp(c, 2f));
            return t;
        }

        private void addJumpRow(final int ply) {
            TextView jump = new TextView(body.getContext());
            jump.setText("→ 跳到第 " + ply + " 手（离谱处）");
            jump.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            jump.setTextColor(Theme.tint());
            int pad = (int) Theme.dp(body.getContext(), 12f);
            jump.setPadding(pad, pad, pad, pad);
            jump.setOnClickListener(v -> onJumpToPly.accept(ply));
            body.addView(jump, new LinearLayout.LayoutParams(-1, -2));
        }

        public Book(Context c) {
            LinearLayout root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            // 第 813 轮：表头高度与左右内缩照 Pro（左 252px、右 1026px @1080）
            // 第 816 轮：表头与"只看推荐/排序"叠在同一行（Pro 的表头下没有额外一行）
            final android.widget.FrameLayout headWrap = new android.widget.FrameLayout(c);
            headWrap.setPadding((int) Theme.dp(c, 28f), 0, (int) Theme.dp(c, 18f), 0);
            tip = new TextView(c);
            tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            tip.setTextColor(Theme.secondaryLabel());
            tip.setSingleLine(true);
            tip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tip.setPadding((int) Theme.dp(c, 2f), 0, (int) Theme.dp(c, 4f), 0);
            headWrap.addView(header(c), new android.widget.FrameLayout.LayoutParams(-1, (int) Theme.dp(c, 34f)));
            root.addView(headWrap, lp(-1, -2));
            root.addView(tip, lp(-1, -2));
            body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            // 第 814 轮：行与表头共用同一左右内缩（左 252px / 右 1026px @1080）
            body.setPadding((int) Theme.dp(c, 28f), 0, (int) Theme.dp(c, 18f), 0);
            ScrollView sv = new ScrollView(c);
            sv.addView(body, lp(-1, -2));
            root.addView(sv, lpfill());
            view = root;
        }

        private View header(Context c) {
            LinearLayout h = new LinearLayout(c);
            h.setOrientation(LinearLayout.HORIZONTAL);
            h.setGravity(Gravity.CENTER_VERTICAL);
            h.setBackgroundColor(Theme.dark ? 0xFF2C2C2E : 0xFFE9E9EE);
            // 第 813 轮：列宽照 Pro 实测（招法 309px / 胜率 258px / 分数 207px ≈ 1 : 0.835 : 0.67）
            h.addView(col(c, "招法", 1f, Theme.label(), true), lpw(0, 1f));
            rateHeader = col(c, "胜率", 0.835f, Theme.label(), false);
            rateHeader.setContentDescription("按胜率从高到低排序");
            rateHeader.setOnClickListener(v -> onOrder.accept(BookCompare.WIN_RATE));
            h.addView(rateHeader, lpw(0, 0.835f));
            scoreHeader = col(c, "分数", 0.67f, Theme.label(), false);
            scoreHeader.setContentDescription("按分数从高到低排序");
            scoreHeader.setOnClickListener(v -> onOrder.accept(BookCompare.SCORE));
            h.addView(scoreHeader, lpw(0, 0.67f));
            return h;
        }

        private TextView col(Context c, String t, float w, int color, boolean left) {
            TextView v = new TextView(c);
            v.setText(t);
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
            v.setTextColor(color);
            v.setGravity(left ? Gravity.CENTER_VERTICAL | Gravity.START : Gravity.CENTER);
            v.setPadding((int) Theme.dp(c, 12f), 0, (int) Theme.dp(c, 12f), 0);
            return v;
        }

        public String sideHint = "";

        public void show(List<OpeningBook.Entry> entries, int depth, String engineBest,
                         java.util.Map<String, Integer> engineScores, boolean inBook, int offBookPly,
                         int engineLines, float cpPerPoint) {
            // 第 1248 轮（用户反馈）：每次刷新必须先把旧行清掉。
            // 之前不清空，addJumpRow 每刷新一次就追加一条 —— 往下滑能看到一串
            // 「→ 跳到第 N 手（离谱处）」，而且越滑越多。
            body.removeAllViews();
            if (!inBook) {
                // 注意：inBook=false 说明"路径某一步库里没有"，此时根节点的候选与当前局面无关
                tip.setText(depth <= 0 ? "已脱谱（开局库没匹配上这几手）"
                        : "已脱谱（库内匹配到第 " + depth + " 步），下面的候选不再适用");
                if (offBookPly > 0) addJumpRow(offBookPly);
                return;
            }
            boolean bestInBook = false;
            List<OpeningBook.Entry> ordered = BookCompare.orderForDisplay(
                    entries, engineScores, cpPerPoint, orderMode, sortByDelta, depth);
            for (OpeningBook.Entry e : ordered) {
                if (engineBest != null && engineBest.equals(e.uci)) bestInBook = true;
            }
            if (entries.isEmpty()) {
                tip.setText(depth == 0 ? "开局库从第一步就能匹配，走几步试试"
                        : "已脱谱（库内匹配到第 " + depth + " 步）");
                if (offBookPly > 0) addJumpRow(offBookPly);
                return;
            }
            String cmp = engineBest == null ? ""
                    : (bestInBook ? " · 引擎首选在库内" : " · 引擎首选不在库内");
            // 带上"引擎另给几条"：库的 7 变与分析的 3 条是两个来源（第 650 轮）
            String lines = engineLines > 0 ? " · 引擎另给 " + engineLines + " 条" : "";
            // 压成一行：主变在候选行里看得见，这里只报"匹配多少步/几个变/引擎首选在不在库内"（第 505 轮）
            // 第 1062 轮（用户要求：库内要有败招）：先算本节点最佳分与败招条数
            float bestScore = -1e9f;
            for (OpeningBook.Entry e0 : ordered) bestScore = Math.max(bestScore, e0.score);
            int blunders = 0;
            for (OpeningBook.Entry e0 : ordered) {
                if (bestScore - e0.score >= 1.5f) blunders++;
            }
            tip.setText((sideHint.isEmpty() ? "" : sideHint + "走 · ")
                + "库内 " + depth + " 步 · " + entries.size() + " 变" + lines + cmp
                + " · 分数以引擎为准" + (blunders > 0 ? " · 含败招 " + blunders + " 条" : " · 全为正着"));
            for (OpeningBook.Entry e : ordered) {
                boolean isBlunder = bestScore - e.score >= 1.5f;   // 比本节点最佳差 ≥1.5 兵 → 败招
                LinearLayout row = new LinearLayout(view.getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                // 开局库行 42dp → 38dp：与候选行保持一档之差，避免"面板里两种行高"（第 490 轮）
                // 第 814 轮：库表行高照 Pro（120px ≈ 46dp，行距 123px）
                int h = (int) Theme.dp(view.getContext(), 40f);
                boolean isBest = engineBest != null && engineBest.equals(e.uci);
                boolean weak = OpeningBook.isWeak(e.rate);
                // 表格列：招法（居中、青字）/ 胜率（青底胶囊）/ 分数（右对齐），照参考实现
                TextView name = col(view.getContext(),
                        (isBest ? "★ " : "") + e.name
                                + (isBlunder ? "（败）" : (weak ? "（库内不推荐）" : "")), 1.25f,
                        isBlunder ? Theme.red() : (isBest ? Theme.tint()
                                : (weak ? Theme.secondaryLabel() : Theme.tint())), true);
                name.setGravity(Gravity.CENTER);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);   // 长标签（含"库内不推荐"）末尾省略，不再硬切（第 543 轮）
                row.addView(name, lpw(0, 1.25f));
                TextView ratePill = pill(view.getContext(), String.format(java.util.Locale.US, "%.2f%%", e.rate));   // 与 Pro 一致：两位小数（第 568 轮）
                LinearLayout rateBox = new LinearLayout(view.getContext());
                rateBox.setGravity(Gravity.CENTER);
                rateBox.addView(ratePill, new LinearLayout.LayoutParams(-2, -2));
                row.addView(rateBox, lpw(0, 1f));
                Integer delta = BookCompare.delta(e, engineScores, cpPerPoint);
                float value = BookCompare.displayScore(e, engineScores, cpPerPoint);
                String scoreText = Float.isFinite(value)
                        ? String.format(java.util.Locale.US, "%+.2f", value) : "—";
                int scoreColor = BookCompare.notable(delta) || value < 0 ? Theme.red() : Theme.green();
                TextView score = col(view.getContext(), scoreText, 1f, scoreColor, false);
                row.addView(score, lpw(0, 0.95f));   // 第 1061 轮：分数列加宽，避免 cp 值折行
                final OpeningBook.Entry ent = e;
                row.setOnClickListener(v -> onPick.accept(ent));
                row.setClickable(true);
                body.addView(row, lp(-1, h));
            }
        }
    }

    /** 导航：着法树列表 + 注释框。 */
    public static final class Nav {
        public final View view;
        private final LinearLayout body;
        private final EditText comment;

        public Nav(Context c) {
            LinearLayout root = new LinearLayout(c);
            root.setOrientation(LinearLayout.HORIZONTAL);
            ScrollView sv = new ScrollView(c);
            body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            sv.addView(body, lp(-1, -2));
            // 高度用 wrap：面板整体被外层 ScrollView 包着，这里再填满会把行裁掉（变着根本看不见）
            root.addView(sv, new LinearLayout.LayoutParams(0, -2, 1f));
            comment = new EditText(c);
            comment.setHint("在这里输入注释");
            comment.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            comment.setGravity(Gravity.TOP);
            comment.setBackgroundColor(Theme.dark ? 0xFF1C1C1E : 0xFFFFFFFF);
            root.addView(comment, lpw((int) Theme.dp(c, 130f), 0f));
            view = root;
        }

        public EditText comment() { return comment; }

        /** 正在把节点里的注释灌进输入框：此时 textChanged 不要再写回节点，免得打架。 */
        private boolean loading;

        /** 把某个节点的注释显示到输入框（内容相同就不动，避免打断光标）。 */
        public void setComment(String text) {
            String t = text == null ? "" : text;
            if (t.equals(comment.getText().toString())) return;
            loading = true;
            comment.setText(t);
            comment.setSelection(t.length());
            loading = false;
        }

        /** 输入框内容变化时回调（用户手打才会触发，程序 setComment 不会）。 */
        public void onCommentChanged(java.util.function.Consumer<String> sink) {
            comment.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(android.text.Editable e) {
                    if (!loading) sink.accept(e.toString());
                }
            });
        }

        /** 跳转后要做的事（刷新状态栏/面板/重开分析）；由 MainActivity 注入。 */
        private Runnable onJump = () -> { };

        /** 长按主变某一行 → 单手小结；由 MainActivity 注入。 */
        private java.util.function.Consumer<GameTree.Node> onInspect = n -> { };

        public void setOnInspect(java.util.function.Consumer<GameTree.Node> c) {
            onInspect = c == null ? (n -> { }) : c;
        }

        public void setOnJump(Runnable r) {
            onJump = r == null ? (() -> { }) : r;
        }

        public void show(GameTree tree) {
            body.removeAllViews();
            // 根节点没有任何着法时给一句引导，别留一片空白（导入棋谱后回到起点就是这种情况）
            if (tree.path().isEmpty() && tree.root.children.isEmpty()) {
                TextView tip = new TextView(view.getContext());
                tip.setText("还没有走棋：点棋盘落子，或从开局库选一手；导入棋谱后可按「下一步」逐着回看");
                tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                tip.setTextColor(Theme.secondaryLabel());
                int pad = (int) Theme.dp(view.getContext(), 12f);
                tip.setPadding(pad, pad, pad, pad);
                body.addView(tip, lp(-1, -2));
                return;
            }
            int step = 0;
            // 顶部一行概览：共几手、当前在第几手（长对局翻起来有参照）
            if (!tree.path().isEmpty()) {
                TextView sum = new TextView(view.getContext());
                int now = 0;
                java.util.List<GameTree.Node> pathNow = tree.path();
                for (int i = 0; i < pathNow.size(); i++) if (pathNow.get(i) == tree.cur) now = i + 1;
                sum.setText("共 " + pathNow.size() + " 手 · 当前第 " + now + " 手");
                sum.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                sum.setTextColor(Theme.secondaryLabel());
                int padSum = (int) Theme.dp(view.getContext(), 12f);
                sum.setPadding(padSum, padSum, padSum, padSum / 2);
                body.addView(sum, lp(-1, -2));
            }
            // 根节点但已有分支（导入棋谱后就是这个状态）：把一级着法列出来，别让用户以为没导进去
            if (tree.path().isEmpty() && !tree.root.children.isEmpty()) {
                TextView tip0 = new TextView(view.getContext());
                tip0.setText("当前在起点，以下是第一手（共 " + tree.root.children.size() + " 种走法）：");
                tip0.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                tip0.setTextColor(Theme.secondaryLabel());
                int pad0 = (int) Theme.dp(view.getContext(), 12f);
                tip0.setPadding(pad0, pad0, pad0, 0);
                body.addView(tip0, lp(-1, -2));
                for (final GameTree.Node child : tree.root.children) {
                    TextView v0 = new TextView(view.getContext());
                    v0.setText("1. " + child.san
                            + (child.children.size() > 0 ? " →（后续 " + child.children.size() + " 种）" : ""));
                    v0.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_BODY);
                    v0.setTextColor(Theme.label());
                    v0.setPadding((int) Theme.dp(view.getContext(), 12f), 0,
                            (int) Theme.dp(view.getContext(), 8f), 0);
                    v0.setGravity(Gravity.CENTER_VERTICAL);
                    v0.setOnClickListener(x -> {
                        tree.gotoNode(child);
                        onJump.run();
                    });
                    body.addView(v0, lp(-1, (int) Theme.dp(view.getContext(), 36f)));
                }
                return;
            }
            for (GameTree.Node n : tree.path()) {
                step++;
                boolean now = n == tree.cur;
                // 逐手标出"在库 / 脱谱"：用户能一眼看到自己从第几手开始离开谱招
                String mark = (n.flag & GameTree.FLAG_BOOK) != 0
                        ? "  库" + fmtScore(n.score)
                        : "  · 脱谱";
                if (n.parent != null && n.parent.engineBest != null
                        && n.parent.engineBest.equals(Notation.packedToUci(n.packed))) {
                    mark += " ✔";
                }
                if (n.engineDepth >= 0) {
                    mark += " · " + fmtScore(n.engineCp);
                    // 相对上一手的掉分（都按红方视角）：一眼看出这步亏了多少
                    if (n.parent != null && n.parent.engineDepth >= 0) {
                        mark += ScoreDrop.text(n.parent.engineCp, n.engineCp);
                    }
                    if ((n.flag & GameTree.FLAG_BOOK) != 0
                            && BookCompare.diverges(n.score, n.engineCp, n.engineDepth)) {
                        mark += " ⚠";
                    }
                }
                String label = step + ". " + n.san
                        + (n.children.size() > 1 ? " (" + n.children.size() + "变)" : "")
                        + mark
                        + (n.comment == null || n.comment.isEmpty() ? "" : "  「" + shortNote(n.comment) + "」");
                TextView v = new TextView(view.getContext());
                v.setText(label);
                v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_BODY);
                v.setTextColor(now ? Theme.tint() : Theme.label());
                v.getPaint().setFakeBoldText(now);
                v.setAlpha(now ? 1f : 0.72f);   // 当前手最亮，其余淡一点：一眼看出进度位置
                v.setPadding((int) Theme.dp(view.getContext(), 12f), 0,
                        (int) Theme.dp(view.getContext(), 8f), 0);
                v.setGravity(Gravity.CENTER_VERTICAL);
                final GameTree.Node target = n;
                v.setOnClickListener(x -> {
                    tree.gotoNode(target);
                    onJump.run();
                });
                v.setOnLongClickListener(x -> {
                    onInspect.accept(target);
                    return true;
                });
                body.addView(v, lp(-1, (int) Theme.dp(view.getContext(), 36f)));
            }
            addVariations(tree);
        }

        /** 库内分数（cp）→ 带符号两位小数；没记分就空串。 */
        private String fmtScore(int cp) {
            if (cp == 0) return "";
            return (cp >= 0 ? " +" : " ") + String.format(java.util.Locale.US, "%.2f", cp / 100f);
        }

        /** 注释太长会把一行撑爆，列表里只显示前 14 个字。 */
        private String shortNote(String s) {
            if (s == null) return "";
            String t = s.replace('\n', ' ').trim();
            return t.length() <= 14 ? t : t.substring(0, 14) + "…";
        }

        /** 变着：把主路径上每个节点的"兄弟着法"列出来，点一下就能切过去。 */
        private void addVariations(GameTree tree) {
            List<GameTree.Node> path = tree.path();
            boolean header = false;
            for (int i = 0; i < path.size(); i++) {
                GameTree.Node n = path.get(i);
                List<GameTree.Node> siblings = n.parent.children;
                if (siblings.size() <= 1) continue;
                for (GameTree.Node alt : siblings) {
                    if (alt == n) continue;
                    if (!header) {
                        TextView h = new TextView(view.getContext());
                        h.setText("变着（点一下切过去）");
                        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                        h.setTextColor(Theme.secondaryLabel());
                        h.setPadding((int) Theme.dp(view.getContext(), 12f),
                                (int) Theme.dp(view.getContext(), 10f),
                                (int) Theme.dp(view.getContext(), 8f), 0);
                        body.addView(h, lp(-1, -2));
                        header = true;
                    }
                    TextView v = new TextView(view.getContext());
                    String note = alt.comment == null || alt.comment.isEmpty() ? ""
                            : "「" + shortNote(alt.comment) + "」";
                    v.setText("  第 " + (i + 1) + " 步 · " + alt.san
                            + (alt.children.isEmpty() ? "" : " …") + note);
                    v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_BODY);
                    v.setTextColor(Theme.label());
                    v.setPadding((int) Theme.dp(view.getContext(), 24f), 0,
                            (int) Theme.dp(view.getContext(), 8f), 0);
                    v.setGravity(Gravity.CENTER_VERTICAL);
                    final GameTree.Node target = alt;
                    v.setOnClickListener(x -> {
                        tree.gotoNode(target);
                        onJump.run();
                    });
                    // 长按删掉这条分支（连带它后面的所有着法）。
                    // 注意：删完要回到用户原来站的那一手，除非那一手正好在被删的子树里。
                    v.setOnLongClickListener(x -> {
                        GameTree.Node stay = tree.cur;
                        boolean stayInside = stay == target || GameTree.isAncestor(target, stay);
                        tree.gotoNode(target);
                        tree.deleteCurrent();
                        if (!stayInside) tree.gotoNode(stay);
                        onJump.run();
                        return true;
                    });
                    body.addView(v, lp(-1, (int) Theme.dp(view.getContext(), 32f)));
                }
            }
        }
    }

    /** 编辑：棋子抽屉 + 操作按钮。 */
    public static final class Edit {
        public final View view;
        public final Bars.ChessPalette palette;
        /** 点「完成」：退出编辑模式并把当前盘面当成新的根局面；由 MainActivity 注入。 */
        private Runnable onDone = () -> { };
    private Runnable onClear = () -> { };
    private Runnable onSide = () -> { };
    private TextView sideTag;

        /** 「清空棋盘」：把盘面清成空盘（等用户摆子）。 */
    public void setOnClear(Runnable r) { onClear = r == null ? (() -> { }) : r; }

    /** 「红方/黑方」：切换轮到谁走。 */
    public void setOnSide(Runnable r) { onSide = r == null ? (() -> { }) : r; }

    /** 更新行尾那一侧的文案。 */
    public void side(boolean red) { if (sideTag != null) sideTag.setText(red ? "红方" : "黑方"); }

    public void setOnDone(Runnable r) {
            onDone = r == null ? (() -> { }) : r;
        }

        public Edit(Context c) {
            LinearLayout root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            palette = new Bars.ChessPalette(c);
            root.addView(palette, lp(-1, -2));
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            TextView clear = tag(c, "清空棋盘");
            clear.setOnClickListener(v -> onClear.run());
            row.addView(clear, lpw(-2, 0f));
            sideTag = tag(c, "红方");
            sideTag.setOnClickListener(v -> onSide.run());
            row.addView(sideTag, lpw(-2, 0f));
            TextView done = tag(c, "完成");
            done.setOnClickListener(v -> onDone.run());
            row.addView(done, lpw(-2, 0f));
            root.addView(row, lp(-1, (int) Theme.dp(c, 40f)));
            view = root;
        }

        private TextView tag(Context c, String t) {
            TextView v = new TextView(c);
            v.setText(t);
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            v.setTextColor(Theme.tint());
            v.setPadding((int) Theme.dp(c, 16f), (int) Theme.dp(c, 10f),
                    (int) Theme.dp(c, 16f), (int) Theme.dp(c, 10f));
            return v;
        }
    }

    /** 连线：权限状态 + 校准 + 启停，全部走本地截屏与无障碍。 */
    public static final class Connect {
        public interface Act {
            void overlay();
            void accessibility();
            void calibrate();
            void start();
            void stop();
            void apply();
            void testMove();
            void side();
            void gesture();
            void testTarget();
    
            void variants();
        }

        public final View view;
        private final Kit.Row overlayRow;
        private final Kit.Row a11yRow;
        private final Kit.Row sideRow;
        private final Kit.Row gestureRow;
        private final Kit.Row variantRow;
        private final TextView tip;

        public Connect(Context c, Act act) {
            LinearLayout root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            Kit.Group g = new Kit.Group(c, "连线", null);
            overlayRow = new Kit.Row(c, "1、悬浮窗权限", Kit.Row.CHEVRON, null);
            overlayRow.onClick(act::overlay);
            a11yRow = new Kit.Row(c, "2、无障碍模式", Kit.Row.CHEVRON, null);
            a11yRow.onClick(act::accessibility);
            sideRow = new Kit.Row(c, "我方执红/执黑", Kit.Row.CHEVRON, null);
            sideRow.onClick(act::side);
            gestureRow = new Kit.Row(c, "走子手势", Kit.Row.CHEVRON, null);
            gestureRow.onClick(act::gesture);
            variantRow = new Kit.Row(c, "已学高亮模板（连点两次清除）", Kit.Row.CHEVRON, null);
            variantRow.onClick(act::variants);
            Kit.Row cal = new Kit.Row(c, "3、校准位置（目标 App 里用悬浮条校准）", Kit.Row.CHEVRON, null);
            cal.onClick(act::calibrate);
            Kit.Row go = new Kit.Row(c, "4、开启连线", Kit.Row.CHEVRON, null);
            go.onClick(act::start);
            go.accent(hsh.ou.zz.ios.Theme.tint());
            Kit.Row stopR = new Kit.Row(c, "5、停止连线", Kit.Row.CHEVRON, null);
            stopR.onClick(act::stop);
            Kit.Row use = new Kit.Row(c, "把识别到的局面载入棋盘", Kit.Row.CHEVRON, null);
            use.onClick(act::apply);
            Kit.Row test = new Kit.Row(c, "自测：走一次手势", Kit.Row.CHEVRON, null);
            test.onClick(act::testMove);
            Kit.Row testTarget = new Kit.Row(c, "试走一步：在目标 App 里点悬浮条「试走」", Kit.Row.CHEVRON, null);
            testTarget.onClick(act::testTarget);

            g.add(overlayRow);
            g.add(a11yRow);
            g.add(sideRow);
            g.add(gestureRow);
            g.add(variantRow);
            g.add(test);
            g.add(testTarget);

            g.add(cal);
            g.add(go);
            g.add(stopR);
            g.add(use);
            root.addView(g, lp(-1, -2));
            tip = new TextView(c);
            tip.setText("请勿让悬浮条遮挡游戏棋盘，否则识别会漏子。识别与走子都只在本机进行。");
            tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            tip.setTextColor(Theme.secondaryLabel());
            tip.setPadding((int) Theme.dp(c, 16f), (int) Theme.dp(c, 6f),
                    (int) Theme.dp(c, 16f), 0);
            root.addView(tip, lp(-1, -2));
            view = root;
        }

        public void status(boolean overlayOn, boolean a11yOn) {
            overlayRow.value(overlayOn ? "已开启" : "未开启");
            a11yRow.value(a11yOn ? "已开启" : "未开启");
        }

        public void side(String s) {
            sideRow.value("red".equals(s) ? "红方" : "黑方");
        }

        public void gesture(String s) {
            gestureRow.value("tap".equals(s) ? "点选" : "拖拽");
        }

        public void variants(int n) {
            variantRow.value(n <= 0 ? "未学" : n + " 个");
        }
    }

    /** 乱走棋：开关、人格、三条滑杆、保守/动态/开局/防重复、统计与上次选择。 */
    public static final class Chaos {
        public interface Act {
            void apply(ChaosConfig config);
            void refresh();
        }

        public final View view;
        private final CheckBox enable;
        private final Segmented profile;
        private final SliderRow maxLoss;
        private final SliderRow temperature;
        private final SliderRow bestFloor;
        private final CheckBox guard;
        private final CheckBox dynamic;
        private final CheckBox opening;
        private final CheckBox antiRepeat;
        private final TextView statsView;
        private final TextView lastView;
        private final Act act;
        private ChaosConfig current;
        private boolean updating;

        public Chaos(Context c, Act act) {
            this.act = act;
            LinearLayout body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            int p = (int) Theme.dp(c, 12f);

            TextView title = new TextView(c);
            title.setText("乱走棋 · 受控 Top-3");
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            title.setTextColor(Theme.label());
            title.setPadding(p, p, p, (int) Theme.dp(c, 2f));
            body.addView(title, lp(-1, -2));

            TextView hint = new TextView(c);
            hint.setText("大部分仍走正着；第二/第三好招受最大损失与保守模式约束。");
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            hint.setTextColor(Theme.secondaryLabel());
            hint.setPadding(p, 0, p, (int) Theme.dp(c, 6f));
            body.addView(hint, lp(-1, -2));

            enable = check(c, body, "启用乱走棋（关闭时只走引擎最优）");
            profile = new Segmented(c);
            profile.items(Arrays.asList("稳健", "均衡", "狂野", "刺客", "防守"));
            profile.listener(i -> {
                if (updating) return;
                applyProfile(i);
            });
            body.addView(profile, lp(-1, (int) Theme.dp(c, 38f)));

            maxLoss = new SliderRow(c, body, "最大损失", 100, 40, "cp");
            temperature = new SliderRow(c, body, "温度", 100, 22, "");
            bestFloor = new SliderRow(c, body, "最优保底", 100, 75, "%");

            guard = check(c, body, "保守模式（非最优只在小损失内）");
            dynamic = check(c, body, "动态调温（领先更敢乱走）");
            opening = check(c, body, "开局多样性");
            antiRepeat = check(c, body, "避免三次重复");

            statsView = text(c, body, "尚无统计");
            lastView = text(c, body, "尚无选择");

            enable.setOnCheckedChangeListener((b, v) -> apply());
            maxLoss.bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                    maxLoss.value.setText(v + "cp");
                    if (!updating && fromUser) apply();
                }
                public void onStartTrackingTouch(SeekBar s) { }
                public void onStopTrackingTouch(SeekBar s) { }
            });
            temperature.bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                    temperature.value.setText(String.format("%.1f", (float) v));
                    if (!updating && fromUser) apply();
                }
                public void onStartTrackingTouch(SeekBar s) { }
                public void onStopTrackingTouch(SeekBar s) { }
            });
            bestFloor.bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                    bestFloor.value.setText(v + "%");
                    if (!updating && fromUser) apply();
                }
                public void onStartTrackingTouch(SeekBar s) { }
                public void onStopTrackingTouch(SeekBar s) { }
            });
            guard.setOnCheckedChangeListener((b, v) -> apply());
            dynamic.setOnCheckedChangeListener((b, v) -> apply());
            opening.setOnCheckedChangeListener((b, v) -> apply());
            antiRepeat.setOnCheckedChangeListener((b, v) -> apply());

            ScrollView sv = new ScrollView(c);
            sv.addView(body, lp(-1, -2));
            view = sv;
        }

        public void show(ChaosConfig cfg, ChaosStats stats, ChaosDecision last) {
            if (cfg == null) return;
            current = cfg;
            updating = true;
            enable.setChecked(cfg.enabled());
            profile.select(profileIndex(cfg.profile()), false);
            maxLoss.bar.setProgress(Math.min(100, Math.max(0, cfg.maxLossCp())));
            temperature.bar.setProgress(Math.min(100, Math.max(1, (int) Math.round(cfg.temperature()))));
            bestFloor.bar.setProgress(Math.min(100, Math.max(0, (int) Math.round(cfg.bestFloor() * 100))));
            maxLoss.value.setText(cfg.maxLossCp() + "cp");
            temperature.value.setText(String.format("%.1f", cfg.temperature()));
            bestFloor.value.setText(Math.round(cfg.bestFloor() * 100) + "%");
            guard.setChecked(cfg.guard());
            dynamic.setChecked(cfg.dynamic());
            opening.setChecked(cfg.openingBoost());
            antiRepeat.setChecked(cfg.antiRepeat());
            statsView.setText(stats == null ? "尚无统计" : stats.summary());
            lastView.setText(last == null ? "尚无选择" : last.describe());
            updating = false;
        }

        private void applyProfile(int index) {
            ChaosProfile p = profileOf(index);
            updating = true;
            maxLoss.bar.setProgress(Math.min(100, p.maxLossCp()));
            temperature.bar.setProgress(Math.min(100, Math.max(1, (int) Math.round(p.temperature()))));
            bestFloor.bar.setProgress(Math.min(100, (int) Math.round(p.bestFloor() * 100)));
            maxLoss.value.setText(p.maxLossCp() + "cp");
            temperature.value.setText(String.format("%.1f", p.temperature()));
            bestFloor.value.setText(Math.round(p.bestFloor() * 100) + "%");
            guard.setChecked(p.guard());
            updating = false;
            apply();
        }

        private void apply() {
            if (updating || current == null) return;
            ChaosProfile p = profileOf(profile.selected());
            current = ChaosConfig.builder(p)
                    .enabled(enable.isChecked())
                    .topK(current.topK())
                    .maxLossCp(maxLoss.bar.getProgress())
                    .temperature(Math.max(1, temperature.bar.getProgress()))
                    .bestFloor(bestFloor.bar.getProgress() / 100.0d)
                    .guard(guard.isChecked())
                    .dynamic(dynamic.isChecked())
                    .openingBoost(opening.isChecked())
                    .antiRepeat(antiRepeat.isChecked())
                    .seed(current.seed())
                    .build();
            act.apply(current);
        }

        private static ChaosProfile profileOf(int index) {
            switch (index) {
                case 0: return ChaosProfile.STEADY;
                case 2: return ChaosProfile.WILD;
                case 3: return ChaosProfile.ASSASSIN;
                case 4: return ChaosProfile.FORTRESS;
                default: return ChaosProfile.BALANCED;
            }
        }

        private static int profileIndex(ChaosProfile p) {
            switch (p) {
                case STEADY: return 0;
                case WILD: return 2;
                case ASSASSIN: return 3;
                case FORTRESS: return 4;
                default: return 1;
            }
        }

        private static CheckBox check(Context c, LinearLayout parent, String text) {
            CheckBox b = new CheckBox(c);
            b.setText(text);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            b.setTextColor(Theme.label());
            int p = (int) Theme.dp(c, 10f);
            b.setPadding(p, (int) Theme.dp(c, 3f), p, (int) Theme.dp(c, 3f));
            parent.addView(b, lp(-1, -2));
            return b;
        }

        private static TextView text(Context c, LinearLayout parent, String text) {
            TextView v = new TextView(c);
            v.setText(text);
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            v.setTextColor(Theme.secondaryLabel());
            v.setPadding((int) Theme.dp(c, 12f), (int) Theme.dp(c, 4f),
                    (int) Theme.dp(c, 12f), (int) Theme.dp(c, 4f));
            parent.addView(v, lp(-1, -2));
            return v;
        }

        private static final class SliderRow {
            final SeekBar bar;
            final TextView value;

            SliderRow(Context c, LinearLayout parent, String title, int max, int initial, String suffix) {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int p = (int) Theme.dp(c, 12f);
                row.setPadding(p, 0, p, 0);

                TextView label = new TextView(c);
                label.setText(title);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                label.setTextColor(Theme.secondaryLabel());
                row.addView(label, new LinearLayout.LayoutParams(0, -2, 0.9f));

                bar = new SeekBar(c);
                bar.setMax(max);
                bar.setProgress(initial);
                row.addView(bar, new LinearLayout.LayoutParams(0, -2, 1.8f));

                value = new TextView(c);
                value.setText(initial + suffix);
                value.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
                value.setTextColor(Theme.label());
                value.setGravity(Gravity.END);
                row.addView(value, new LinearLayout.LayoutParams(0, -2, 0.55f));

                parent.addView(row, lp(-1, -2));
            }
        }
    }

    private static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private static LinearLayout.LayoutParams lpfill() {
        return new LinearLayout.LayoutParams(-1, 0, 1f);
    }

    private static LinearLayout.LayoutParams lpw(int w, float weight) {
        return new LinearLayout.LayoutParams(w, -2, weight);
    }

    /** 候选行的文字排版（点击复用同一份格式，避免两处写法漂移）。 */
    private static String rowText(String a, String b, String score) {
        return String.format("%-8s %-8s %s", a, b, score);
    }

    /**
     * 第 1057 轮：候选行改成 Pro 的三列表（招法 / 胜率 / 分数）。
     *
     * <p>原来是一行居中文本 `★ 招法  深N  分数`，靠空格对齐；Pro 是真正的三列，
     * 招法青绿、胜率浅青气泡、分数右对齐。这里用横向 LinearLayout 实现，避免依赖等宽字体。
     */
    static final class CandRow extends LinearLayout {
        final TextView mv, rate, sc;
        /** 第 1255 轮：行号（1/2/3，与棋盘箭头对应）。 */
        TextView idx;
        /** 这一行是第几条（0 基）。 */
        int ordinal;

        CandRow(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding((int) Theme.dp(c, 12f), 0, (int) Theme.dp(c, 12f), 0);

            idx = new TextView(c);
            idx.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
            idx.setTextColor(Theme.tertiaryLabel());
            idx.setGravity(Gravity.CENTER);
            addView(idx, new LinearLayout.LayoutParams((int) Theme.dp(c, 16f), -2));

            mv = new TextView(c);
            mv.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            mv.setTextColor(Theme.tint());
            mv.setSingleLine(true);
            addView(mv, new LinearLayout.LayoutParams(0, -2, 1f));

            rate = new TextView(c);
            rate.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
            rate.setTextColor(Theme.tint());
            rate.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
            pill.setColor(hsh.ou.zz.ios.Theme.proPill());
            pill.setCornerRadius(Theme.dp(c, 9f));
            rate.setBackground(pill);
            rate.setPadding((int) Theme.dp(c, 8f), (int) Theme.dp(c, 1f),
                    (int) Theme.dp(c, 8f), (int) Theme.dp(c, 1f));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    (int) Theme.dp(c, 58f), -2);
            rlp.rightMargin = (int) Theme.dp(c, 10f);
            addView(rate, rlp);

            sc = new TextView(c);
            sc.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            sc.setTextColor(Theme.label());
            sc.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            addView(sc, new LinearLayout.LayoutParams((int) Theme.dp(c, 64f), -2));
        }

        void set(String move, String rateText, String scoreText) {
            if (idx != null) idx.setText(ordinal < 3 ? String.valueOf(ordinal + 1) : "");
            mv.setText(move);
            rate.setText(rateText);
            sc.setText(scoreText);
        }
    }

    /** 表头（招法 / 胜率 / 分数），与 CandRow 同宽同边距。 */
    static View tableHead(Context c) {
        CandRow header = new CandRow(c);
        header.mv.setText("招法");
        header.rate.setText("胜率");
        header.sc.setText("分数");
        header.rate.setBackground(null);
        for (TextView label : new TextView[]{header.mv, header.rate, header.sc}) {
            label.setTextColor(Theme.secondaryLabel());
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
        }
        return header;
    }

    private static TextView row(Context c, String a, String b, String score) {
        TextView v = new TextView(c);
        v.setText(rowText(a, b, score));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        v.setTextColor(Theme.label());
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding((int) Theme.dp(c, 12f), 0, (int) Theme.dp(c, 12f), 0);
        return v;
    }
}

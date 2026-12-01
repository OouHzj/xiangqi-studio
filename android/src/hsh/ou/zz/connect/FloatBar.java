package hsh.ou.zz.connect;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;

import hsh.ou.zz.Board;
import hsh.ou.zz.Skin;
import hsh.ou.zz.ios.Theme;

/** 连线悬浮条：一条可拖动的细工具条 + 一个可折叠的小棋盘。 */
public final class FloatBar {
    public interface Listener {
        void onOnce();

        void onToggleAuto();

        void onTogglePause();

        void onCalibrate();

        void onTestTarget();
        /** 诊断：用无障碍在目标 App 屏幕中心点一下，验证手势是否被目标接受（第 694 轮）。 */
        void onProbeTap();

        void onCopy();

        void onClose();

        void onBoard();
    }

    private final Context ctx;
    private final Root root;
    private final StatusLine line;
    private final Buttons buttons;
    private final MiniBoard mini;
    private final Listener listener;
    private boolean boardShown;

    public FloatBar(Context c, Listener l) {
        ctx = c;
        listener = l;
        root = new Root(c);
        root.setOrientation(LinearLayout.VERTICAL);
        line = new StatusLine(c);
        buttons = new Buttons(c, l);
        mini = new MiniBoard(c);
        mini.setVisibility(View.GONE);
        // 固定条宽：7 个按钮各约 46dp；否则 wrap_content 会被小棋盘压到 132dp，按钮文字重叠。
        int barW = (int) Theme.dp(c, 322f);
        root.addView(line, lp(barW, (int) Theme.dp(c, 26f)));
        root.addView(buttons, lp(barW, (int) Theme.dp(c, 40f)));
        root.addView(mini, lp((int) Theme.dp(c, 132f), (int) Theme.dp(c, 158f),
                Gravity.CENTER_HORIZONTAL));
    }

    private static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private static LinearLayout.LayoutParams lp(int w, int h, int g) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.gravity = g;
        return p;
    }

    public void attach(WindowManager wm) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        WindowManager.LayoutParams previous = root.params;
        p.x = previous == null ? (int) Theme.dp(ctx, 10f) : previous.x;
        p.y = previous == null ? (int) Theme.dp(ctx, 90f) : previous.y;
        try {
            wm.addView(root, p);
        } catch (Exception e) {
            line.setText("悬浮窗权限未开启");
        }
        root.params = p;
        root.wm = wm;
    }

    public void detach(WindowManager wm) {
        try {
            wm.removeView(root);
        } catch (Exception ignored) { }
    }

    public void setStatus(String s) {
        root.post(() -> line.setText(s));
    }

    /** Request another composited frame even when the target board is stationary. */
    void refreshCapture() {
        root.post(() -> line.setAlpha(line.getAlpha() == 1f ? .96f : 1f));
    }

    public void setVisible(boolean v) {
        root.post(() -> root.setVisibility(v ? View.VISIBLE : View.GONE));
    }

    /** 自动挪到棋盘外（默认挪到底部），避免悬浮条挡住目标棋盘的子。 */
    public void moveTo(int x, int y) {
        root.post(() -> {
            if (root.params == null || root.wm == null) return;
            root.params.x = x;
            root.params.y = y;
            try {
                root.wm.updateViewLayout(root, root.params);
            } catch (Exception ignored) {
            }
        });
    }

    public void setAuto(boolean on) {
        root.post(() -> buttons.auto.active(on));
    }

    public void setPaused(boolean on) {
        root.post(() -> buttons.pause.active(on));
    }

    /** 只更新小棋盘内容，不改变显示/隐藏；周期扫描不能每帧 toggle，否则条高度会跳。 */
    /** 第 787 轮：画建议着法箭头（看盘模式用）。 */
    public void setSuggestion(int from, int to) {
        root.post(() -> mini.setSuggestion(from, to));
    }

    public void setBoard(int[] sq) {
        root.post(() -> mini.setBoard(sq));
    }

    /** 第 788 轮：看盘模式默认把迷你棋盘展开（画着建议箭头）。 */
    public void showBoard(int[] sq) {
        boardShown = true;
        root.post(() -> {
            if (sq != null) mini.setBoard(sq);
            mini.setVisibility(View.VISIBLE);
        });
    }

    public void toggleBoard(int[] sq) {
        boardShown = !boardShown;
        mini.setBoard(sq);
        mini.setVisibility(boardShown ? View.VISIBLE : View.GONE);
    }

    /** 工具条本体：背景圆角 + 拖动。 */
    static final class Root extends LinearLayout {
        final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        WindowManager wm;
        WindowManager.LayoutParams params;
        private float downX, downY, startX, startY;
        private boolean moved;

        Root(Context c) {
            super(c);
            bg.setColor(Theme.alpha(0xFF1C1C1E, 0.86f));
            setWillNotDraw(false);
            setPadding((int) Theme.dp(c, 8f), (int) Theme.dp(c, 4f),
                    (int) Theme.dp(c, 8f), (int) Theme.dp(c, 4f));
        }

        @Override protected void onDraw(Canvas canvas) {
            r.set(0, 0, getWidth(), getHeight());
            float rad = Theme.dp(getContext(), 10f);
            canvas.drawRoundRect(r, rad, rad, bg);
            super.onDraw(canvas);

        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            return handle(e);
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getRawX();
                downY = e.getRawY();
                startX = params == null ? 0 : params.x;
                startY = params == null ? 0 : params.y;
                moved = false;
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && params != null) {
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (Math.abs(dx) + Math.abs(dy) > Theme.dp(getContext(), 8f)) moved = true;
                if (moved) {
                    params.x = (int) (startX + dx);
                    params.y = (int) (startY + dy);
                    try {
                        wm.updateViewLayout(this, params);
                    } catch (Exception ignored) { }
                }
            }
            return super.dispatchTouchEvent(e);
        }

        private boolean handle(MotionEvent e) {
            return moved;
        }
    }

    static final class StatusLine extends View {
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String s = "连线未启动";

        StatusLine(Context c) {
            super(c);
            text.setColor(0xFFEDEDED);
            text.setTextSize(Theme.sp(c, Theme.FONT_CAPTION));
        }

        void setText(String v) {
            s = v;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawText(s, Theme.dp(getContext(), 4f),
                    getHeight() * 0.68f, text);
        }
    }

    /** 六个动作按钮，横排。 */
    static final class Buttons extends View {
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Cell analyse = new Cell("分析");
        final Cell auto = new Cell("走子");
        final Cell pause = new Cell("暂停");
        final Cell board = new Cell("棋盘");
        final Cell calib = new Cell("校准");
        final Cell test = new Cell("试走");
        final Cell probe = new Cell("试触");
        final Cell copy = new Cell("复制");
        final Cell close = new Cell("关闭");
        private final Cell[] cells = {analyse, auto, pause, board, calib, test, probe, copy, close};
        private final FloatBar.Listener l;

        Buttons(Context c, FloatBar.Listener l) {
            super(c);
            this.l = l;
            label.setColor(0xFFEDEDED);
            label.setTextSize(Theme.sp(c, Theme.FONT_FOOTNOTE));
            label.setTextAlign(Paint.Align.CENTER);
            bg.setColor(Theme.alpha(0xFF0A84FF, 0.9f));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            float cw = getWidth() / cells.length;
            int i = (int) (e.getX() / Math.max(1f, cw));
            if (i < 0 || i >= cells.length) return true;
            switch (i) {
                case 0: l.onOnce(); break;
                case 1: l.onToggleAuto(); break;
                case 2: l.onTogglePause(); break;
                case 3: l.onBoard(); break;
                case 4: l.onCalibrate(); break;
                case 5: l.onTestTarget(); break;
                case 6: l.onProbeTap(); break;
                case 7: l.onCopy(); break;
                default: l.onClose(); break;
            }
            return true;
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), cw = w / cells.length;
            for (int i = 0; i < cells.length; i++) {
                float x = i * cw;
                if (cells[i].on) {
                    canvas.drawRoundRect(new RectF(x + 3f, 3f, x + cw - 3f, h - 3f),
                            Theme.dp(getContext(), 6f), Theme.dp(getContext(), 6f), bg);
                }
                canvas.drawText(cells[i].text, x + cw / 2f, h * 0.65f, label);
            }
        }
    }

    static final class Cell {
        final String text;
        boolean on;

        Cell(String t) { text = t; }

        void active(boolean v) { on = v; }
    }

    /** 小棋盘：只画底图与子，用来核对识别结果。 */
    static final class MiniBoard extends View {
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private int[] sq;
        private Skin skin;
        // 第 787 轮：看盘模式下把建议着法画成箭头（不改目标 App，只在本悬浮层显示）
        private int sFrom = -1, sTo = -1;
        private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);

        void setSuggestion(int from, int to) {
            sFrom = from;
            sTo = to;
            invalidate();
        }

        MiniBoard(Context c) {
            super(c);
        }

        void setBoard(int[] s) {
            sq = s;
            if (skin == null) skin = firstSkin(getContext());
            invalidate();
        }

        private static Skin firstSkin(Context c) {
            java.util.List<Skin> all = Skin.loadAll(c);
            return all.isEmpty() ? null : all.get(0);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (skin == null || skin.board == null) return;
            float w = getWidth(), h = getHeight();
            float ar = (float) skin.board.getWidth() / skin.board.getHeight();
            float bw = Math.min(w, h * ar), bh = bw / ar;
            float bl = (w - bw) / 2f, bt = (h - bh) / 2f;
            src.set(0, 0, skin.board.getWidth(), skin.board.getHeight());
            dst.set(bl, bt, bl + bw, bt + bh);
            canvas.drawBitmap(skin.board, src, dst, bmp);
            if (sq == null) return;
            float cw = bw * skin.cellX, ch = bh * skin.cellY;
            float ox = bl + bw * skin.left, oy = bt + bh * skin.top;
            float d = cw * skin.pieceRatio;
            for (int i = 0; i < 90; i++) {
                if (sq[i] == 0) continue;
                android.graphics.Bitmap b = skin.bitmapFor(sq[i]);
                if (b == null) continue;
                float x = ox + Board.file(i) * cw, y = oy + Board.rank(i) * ch;
                dst.set(x - d / 2f, y - d / 2f, x + d / 2f, y + d / 2f);
                canvas.drawBitmap(b, null, dst, bmp);
            }
            // 建议着法箭头
            if (sFrom >= 0 && sTo >= 0) {
                float x1 = bl + (sFrom % 9) / 8f * bw, y1 = bt + (sFrom / 9) / 9f * bh;
                float x2 = bl + (sTo % 9) / 8f * bw, y2 = bt + (sTo / 9) / 9f * bh;
                arrow.setColor(0xFFFF9800);
                arrow.setStrokeWidth(Math.max(3f, bw * 0.03f));
                arrow.setStyle(Paint.Style.STROKE);
                canvas.drawLine(x1, y1, x2, y2, arrow);
                arrow.setStyle(Paint.Style.FILL);
                canvas.drawCircle(x1, y1, Math.max(4f, bw * 0.035f), arrow);
                double ang = Math.atan2(y2 - y1, x2 - x1);
                float r = Math.max(7f, bw * 0.06f);
                android.graphics.Path head = new android.graphics.Path();
                head.moveTo(x2, y2);
                head.lineTo((float) (x2 - r * Math.cos(ang - 0.5)), (float) (y2 - r * Math.sin(ang - 0.5)));
                head.lineTo((float) (x2 - r * Math.cos(ang + 0.5)), (float) (y2 - r * Math.sin(ang + 0.5)));
                head.close();
                canvas.drawPath(head, arrow);
            }

        }
    }
}

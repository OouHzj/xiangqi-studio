package hsh.ou.zz;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import hsh.ou.zz.ios.Spring;

/** 棋盘视图：底图 + 实测格点阵 + 棋子弹簧动画 + 光圈/落点/指示线/将军标记 + 编辑与翻转。
 *  只负责画和把手势翻成「点了哪个交叉点」，规则判定交给外部 GameTree。 */
public class GameView extends View {
    public interface Tap { void onPoint(int idx); }

    /** 开局动画方位。 */
    public static final int INTRO_CENTER = 0, INTRO_TL = 1, INTRO_TR = 2, INTRO_BL = 3, INTRO_BR = 4;

    private static final int SEL_COLOR = 0xFF00B8A3;   // 与顶栏胶囊/胶囊标签同一个青
    private static final int SEL_FILL = 0x1F00B8A3;    // 选中棋子的淡青底
    private static final int DOT_COLOR = 0x8000B8A3;   // 可走空点：淡青圆点
    private static final int CAP_COLOR = 0x99FF3B30;   // 可吃子：红环（保留语义对比）
    private static final int MARK_COLOR = 0xCCFF9500;
    private static final int ARROW_COLOR = 0xE6FFB300;
    /** 第 1250 轮：对手应手用另一种颜色（参考站是"蓝=推荐、粉=对手应"）。 */
    private static final int ARROW_COLOR_REPLY = 0xE6E8724C;
    private static final int CHECK_COLOR = 0x40FF3B30;

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowHead = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint danger = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final Path head = new Path();

    private Skin skin;
    private Board board;
    private int selected = -1;
    private final List<Integer> targets = new ArrayList<>();
    private final List<int[]> pvArrows = new ArrayList<>();
    private int lastFrom = -1, lastTo = -1;
    private boolean flipped;
    private boolean showArrows = true;
    private boolean showRing = true;
    private boolean editMode;
    private float sizeRatio = 1f;
    private Tap tap;

    private final Spring.Table moveSpring = (Spring.Table) Spring.of(0.34f, 0.72f);
    private long animStartMs;
    private float animMs = 300f;
    private int animFrom = -1, animTo = -1;
    private long introStartMs;
    private float introMs = 700f;
    private boolean introRunning;
    private int introDir = INTRO_CENTER;

    private float cellW, cellH, originX, originY, boardL, boardT, boardR, boardB, pieceSize;

    public GameView(Context c) {
        super(c);
        float density = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.4f * density);
        ring.setColor(SEL_COLOR);
        dot.setColor(DOT_COLOR);
        capRing.setStyle(Paint.Style.STROKE);
        capRing.setStrokeWidth(3f * density);
        capRing.setColor(CAP_COLOR);
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeWidth(2.2f * density);
        mark.setColor(MARK_COLOR);
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeWidth(4.5f * density);
        arrow.setStrokeCap(Paint.Cap.ROUND);
        arrow.setColor(ARROW_COLOR);
        arrowHead.setStyle(Paint.Style.FILL);
        arrowHead.setColor(ARROW_COLOR);
        danger.setStyle(Paint.Style.FILL);
        danger.setColor(CHECK_COLOR);
        setClickable(true);
    }

    public GameView skin(Skin s) { skin = s; invalidate(); return this; }

    public GameView board(Board b) { board = b; invalidate(); return this; }

    public GameView tap(Tap l) { tap = l; return this; }

    public GameView flipped(boolean f) { flipped = f; invalidate(); return this; }

    public boolean isFlipped() { return flipped; }

    public GameView editMode(boolean e) {
        editMode = e;
        selected = -1;
        targets.clear();
        invalidate();
        return this;
    }

    public boolean editMode() { return editMode; }

    public GameView showArrows(boolean v) { showArrows = v; invalidate(); return this; }

    public GameView showRing(boolean v) { showRing = v; invalidate(); return this; }

    public GameView moveDuration(float ms) {
        animMs = Math.max(60f, ms);
        return this;
    }

    public GameView sizeRatio(float r) {
        sizeRatio = Math.max(0.55f, Math.min(1.1f, r));
        invalidate();
        return this;
    }

    /** 重放开局动画：所有子按方位错峰弹入。 */
    public GameView playIntro(int direction, float durationMs) {
        introDir = direction;
        introMs = Math.max(120f, durationMs);
        introStartMs = System.currentTimeMillis();
        introRunning = true;
        invalidate();
        return this;
    }

    public void select(int idx) {
        selected = idx;
        targets.clear();
        if (board != null && idx >= 0 && idx < 90 && !editMode) {
            int p = board.sq[idx];
            if (p != 0 && (p > 0) == board.redToMove) {
                for (int m : board.genMoves(p > 0)) {
                    if (m / 90 == idx && board.legal(m)) targets.add(m % 90);
                }
            }
        }
        invalidate();
    }

    public int selected() { return selected; }

    public List<Integer> targets() { return targets; }

    public void setLastMove(int from, int to) {
        lastFrom = from;
        lastTo = to;
        invalidate();
    }

    public void animateMove(int from, int to) {
        animFrom = from;
        animTo = to;
        animStartMs = System.currentTimeMillis();
        invalidate();
    }

    public void setPvArrows(List<int[]> moves) {
        pvArrows.clear();
        if (moves != null) pvArrows.addAll(moves);
        invalidate();
    }

    /** 原始格点 -> 屏幕坐标（含翻转）。 */
    public float pointX(int idx) {
        int f = Board.file(idx);
        return originX + (flipped ? 8 - f : f) * cellW;
    }

    public float pointY(int idx) {
        int r = Board.rank(idx);
        return originY + (flipped ? 9 - r : r) * cellH;
    }

    /** 屏幕坐标 -> 最近的格点，超出棋盘返回 -1。 */
    public int nearestPoint(float x, float y) {
        // 数学在 BoardHit 里（宿主机有断言：翻转后的下标必须等于 89 - 未翻转下标）
        return BoardHit.index(x, y, originX, originY, cellW, cellH, flipped);
    }

    public float boardLeft() { return boardL; }
    public float boardTop() { return boardT; }
    public float boardRight() { return boardR; }
    public float boardBottom() { return boardB; }
    public float pieceSize() { return pieceSize; }
    public Skin skin() { return skin; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downMs = System.currentTimeMillis();
            return true;
        }
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return super.onTouchEvent(e);
        if (board == null || skin == null) return false;
        int idx = nearestPoint(e.getX(), e.getY());
        if (idx < 0) return false;
        // 按住 550ms 算长按：分享当前局面（不联网，走系统分享面板）
        if (System.currentTimeMillis() - downMs >= 550 && longPress != null) {
            longPress.onPoint(idx);
            return true;
        }
        hsh.ou.zz.ios.Haptics.selection(getContext());
        if (tap != null) tap.onPoint(idx);
        return true;
    }

    /** 长按棋盘回调（由 Activity 注入"分享局面"）。 */
    public interface OnLongPress { void onPoint(int idx); }

    private OnLongPress longPress;
    private long downMs;

    public GameView onLongPress(OnLongPress l) {
        longPress = l;
        return this;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (skin == null || skin.board == null || board == null) return;
        layoutBoard();
        src.set(0, 0, skin.board.getWidth(), skin.board.getHeight());
        dst.set(boardL, boardT, boardR, boardB);
        // 底图不旋转：Pro 象棋在翻转时"楚河汉界"四字仍保持正立（用户第 560 轮明确要求）。
        // 只让棋子与指示按 flipped 做对称映射。
        canvas.drawBitmap(skin.board, src, dst, bitmapPaint);

        drawLastMove(canvas);
        if (showRing && selected >= 0) {
            float sx = pointX(selected), sy = pointY(selected);
            float r = pieceSize * 0.56f;
            selFill.setColor(SEL_FILL);
            canvas.drawCircle(sx, sy, r, selFill);   // 淡青底：远看也能看出"选中了哪颗"
            canvas.drawCircle(sx, sy, r, ring);
        }
        drawTargets(canvas);
        drawCheck(canvas);
        drawPieces(canvas);
        if (showArrows) drawArrows(canvas);
    }

    private void layoutBoard() {
        float w = getWidth(), h = getHeight();
        float ar = (float) skin.board.getWidth() / skin.board.getHeight();
        float rectW = w * sizeRatio, rectH = rectW / ar;
        if (rectH > h * sizeRatio) {
            rectH = h * sizeRatio;
            rectW = rectH * ar;
        }
        boardL = (w - rectW) / 2f;
        boardT = (h - rectH) / 2f;
        boardR = boardL + rectW;
        boardB = boardT + rectH;
        cellW = rectW * skin.cellX;
        cellH = rectH * skin.cellY;
        originX = boardL + rectW * skin.left;
        originY = boardT + rectH * skin.top;
        pieceSize = cellW * skin.pieceRatio;
    }

    private void drawLastMove(Canvas canvas) {
        float half = pieceSize * 0.54f;
        for (int i = 0; i < 2; i++) {
            int idx = i == 0 ? lastFrom : lastTo;
            if (idx < 0) continue;
            float x = pointX(idx), y = pointY(idx);
            canvas.drawRect(x - half, y - half, x + half, y + half, mark);
        }
    }

    private void drawTargets(Canvas canvas) {
        for (int i : targets) {
            float x = pointX(i), y = pointY(i);
            if (board.sq[i] != 0) canvas.drawCircle(x, y, pieceSize * 0.54f, capRing);
            else canvas.drawCircle(x, y, cellW * 0.11f, dot);
        }
    }

    private void drawCheck(Canvas canvas) {
        if (editMode) return;
        int k = board.kingSq(board.redToMove);
        if (k < 0 || !board.attacked(k, !board.redToMove)) return;
        canvas.drawCircle(pointX(k), pointY(k), pieceSize * 0.72f, danger);
    }

    private void drawPieces(Canvas canvas) {
        long now = System.currentTimeMillis();
        boolean moving = animFrom >= 0 && animTo >= 0;
        float moveT = 1f;
        if (moving) {
            moveT = (now - animStartMs) / (float) animMs;
            if (moveT >= 1f) {
                animFrom = -1;
                animTo = -1;
                moving = false;
            } else {
                moveT = moveSpring.getInterpolation(Math.max(0f, moveT));
            }
        }
        float introT = introRunning ? (now - introStartMs) / introMs : 1f;
        if (introT >= 1.6f) introRunning = false;

        for (int i = 0; i < 90; i++) {
            int p = board.sq[i];
            if (p == 0) continue;
            if (moving && i == animTo) continue;
            Bitmap bmp = skin.bitmapFor(p);
            if (bmp == null) continue;
            float scale = 1f, alpha = 1f;
            if (introRunning) {
                float t = introT - introDelay(i);
                if (t <= 0f) continue;
                float e = moveSpring.getInterpolation(Math.min(1f, t));
                scale = 0.25f + 0.75f * e;
                alpha = Math.min(1f, e * 1.6f);
            }
            drawPiece(canvas, bmp, pointX(i), pointY(i), scale, alpha);
        }
        if (moving) {
            int p = board.sq[animTo];
            Bitmap bmp = p != 0 ? skin.bitmapFor(p) : null;
            if (bmp != null) {
                float x = pointX(animFrom) + (pointX(animTo) - pointX(animFrom)) * moveT;
                float y = pointY(animFrom) + (pointY(animTo) - pointY(animFrom)) * moveT;
                drawPiece(canvas, bmp, x, y, 1f, 1f);
            }
        }
        if (introRunning || moving) postInvalidateOnAnimation();
    }

    private void drawPiece(Canvas canvas, Bitmap bmp, float cx, float cy, float scale, float alpha) {
        float d = pieceSize * scale;
        float h = d * bmp.getHeight() / bmp.getWidth();
        dst.set(cx - d / 2f, cy - h / 2f, cx + d / 2f, cy + h / 2f);
        src.set(0, 0, bmp.getWidth(), bmp.getHeight());
        if (alpha < 1f) {
            bitmapPaint.setAlpha((int) (255 * Math.max(0f, Math.min(1f, alpha))));
            canvas.drawBitmap(bmp, src, dst, bitmapPaint);
            bitmapPaint.setAlpha(255);
        } else {
            canvas.drawBitmap(bmp, src, dst, bitmapPaint);
        }
    }

    /** 错峰延迟：越靠近指定方位的角越先出现，总跨度不超过 0.6 个单位时长。 */
    private float introDelay(int idx) {
        int f = Board.file(idx), r = Board.rank(idx);
        float u, v;
        switch (introDir) {
            case INTRO_TL: u = f / 8f; v = r / 9f; break;
            case INTRO_TR: u = (8 - f) / 8f; v = r / 9f; break;
            case INTRO_BL: u = f / 8f; v = (9 - r) / 9f; break;
            case INTRO_BR: u = (8 - f) / 8f; v = (9 - r) / 9f; break;
            default: {
                float dx = (f - 4f) / 4f, dy = (r - 4.5f) / 4.5f;
                u = (float) Math.sqrt(dx * dx + dy * dy);
                v = 0f;
                break;
            }
        }
        return (u + v) * 0.3f;
    }

    private void drawArrows(Canvas canvas) {
        // 没有引擎主变时，用「上一步」画一条指示线——参考实现的"指示线"就是这个
        // （以前只在分析中才画，走子后什么也没有；第 533 轮补）
        if (pvArrows.isEmpty()) {
            if (lastFrom >= 0 && lastTo >= 0) drawArrow(canvas, lastFrom, lastTo);
            return;
        }
        // 第 1250 轮：mv 长度为 3 时，mv[2]==1 表示"对手应手"，用另一色画
        for (int[] mv : pvArrows) drawArrow(canvas, mv[0], mv[1], mv.length > 2 && mv[2] == 1);
    }

    private void drawArrow(Canvas canvas, int from, int to) {
        drawArrow(canvas, from, to, false);
    }

    private void drawArrow(Canvas canvas, int from, int to, boolean reply) {
        arrow.setColor(reply ? ARROW_COLOR_REPLY : ARROW_COLOR);
        arrowHead.setColor(reply ? ARROW_COLOR_REPLY : ARROW_COLOR);
        float x0 = pointX(from), y0 = pointY(from);
        float x1 = pointX(to), y1 = pointY(to);
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1f) return;
        float ux = dx / len, uy = dy / len;
        float shrink = pieceSize * 0.5f;
        float tipX = x1 - ux * shrink, tipY = y1 - uy * shrink;
        canvas.drawLine(x0 + ux * shrink * 0.3f, y0 + uy * shrink * 0.3f, tipX, tipY, arrow);
        float hs = pieceSize * 0.30f;
        head.reset();
        head.moveTo(x1, y1);
        head.lineTo(tipX + uy * hs * 0.6f, tipY - ux * hs * 0.6f);
        head.lineTo(tipX - uy * hs * 0.6f, tipY + ux * hs * 0.6f);
        head.close();
        canvas.drawPath(head, arrowHead);
    }
}

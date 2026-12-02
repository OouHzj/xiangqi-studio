package hsh.ou.zz;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.Gravity;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import hsh.ou.zz.ios.Theme;

final class StudyDialog {
    private final MainActivity activity;
    private final StudySession session;
    private final Dialog dialog;
    private final GameView board;
    private final TextView status;
    private Button hintButton;
    private Button revealButton;
    private final SharedPreferences progress;

    static void open(MainActivity a) {
        String[] items = {"从当前局面推演", "猜当前变着 · 执红", "猜当前变着 · 执黑", "一步杀题库"};
        new AlertDialog.Builder(a).setTitle("棋谱研习").setItems(items, (d, i) -> {
            if (i == 3) { choosePuzzle(a); return; }
            if (i == 0) new StudyDialog(a, StudySession.analysis(a.tree.board)).show();
            else openRecall(a, a.tree, i == 1);
        }).show();
    }

    private static void openRecall(MainActivity a, GameTree game, boolean red) {
        if (game.root.children.isEmpty()) { a.toast("请先载入棋谱或走几步棋"); return; }
        try {
            StudySession session = StudySession.recall(game, red);
            if (session.complete()) { a.toast("这条变着没有所选一方的着法"); return; }
            new StudyDialog(a, session).show();
        } catch (IllegalArgumentException e) {
            a.toast("当前变着无法从起始局面重放");
        }
    }

    private static void choosePuzzle(MainActivity a) {
        SharedPreferences prefs = a.getSharedPreferences("study", Context.MODE_PRIVATE);
        String[] labels = new String[StudySession.PUZZLES];
        for (int i = 0; i < labels.length; i++) {
            String state = prefs.getString("mate." + i, "待练");
            labels[i] = "第 " + (i + 1) + " 题 · " + (i % 2 == 0 ? "红先" : "黑先") + " · " + state;
        }
        new AlertDialog.Builder(a).setTitle("一步杀").setItems(labels,
                (d, i) -> new StudyDialog(a, StudySession.mate(i)).show()).show();
    }

    private StudyDialog(MainActivity a, StudySession session) {
        this.activity = a;
        this.session = session;
        this.progress = a.getSharedPreferences("study", Context.MODE_PRIVATE);
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        board = new GameView(a).skin(a.skin).board(session.work.board);
        board.flipped(session.mode == StudySession.Mode.ANALYSIS ? a.view.isFlipped() : !session.work.board.redToMove);
        board.tap(this::onPoint);
        status = new TextView(a);
        status.setTextSize(18);
        status.setMinLines(2);
    }

    private void show() {
        boolean wide = activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.addView(board, wide ? new LinearLayout.LayoutParams(0, -1, 1) : new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout controls = new LinearLayout(activity);
        controls.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(activity, 8);
        controls.setPadding(pad, pad, pad, pad);
        controls.addView(status);
        LinearLayout commands = row(controls);
        if (session.mode == StudySession.Mode.ANALYSIS) {
            action(commands, "退一步", () -> { session.work.back(); render(""); });
            action(commands, "选变着", this::chooseBranch);
            action(commands, "保存棋谱", this::save);
        } else {
            hintButton = action(commands, "提示起点", () -> help(false));
            revealButton = action(commands, "演示答案", () -> help(true));
            action(commands, "重新练习", () -> { session.restart(); render(""); });
        }
        LinearLayout navigation = row(controls);
        if (session.mode == StudySession.Mode.ANALYSIS) {
            action(navigation, "猜这条变着", () -> new AlertDialog.Builder(activity).setTitle("选择猜谱一方")
                    .setItems(new String[]{"执红", "执黑"}, (d, i) -> openRecall(activity, session.work, i == 0)).show());
        }
        action(navigation, "翻转棋盘", () -> board.flipped(!board.isFlipped()));
        if (session.mode == StudySession.Mode.MATE) {
            action(navigation, "选题", () -> { dialog.dismiss(); choosePuzzle(activity); });
        }
        action(navigation, "关闭", dialog::dismiss);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(controls);
        root.addView(scroll, wide ? new LinearLayout.LayoutParams(0, -1, .85f) : new LinearLayout.LayoutParams(-1, -2));
        dialog.setContentView(root);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) window.setLayout(-1, -1);
        render("");
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER);
        parent.addView(row);
        return row;
    }

    private Button action(LinearLayout row, String label, Runnable task) {
        Button button = new Button(activity);
        button.setText(label);
        button.setTextSize(14);
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(v -> task.run());
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }

    private void render(String message) {
        GameTree game = session.work;
        board.select(-1);
        board.setLastMove(game.cur.isRoot() ? -1 : game.cur.packed / 90, game.cur.isRoot() ? -1 : game.cur.packed % 90);
        String turn = game.board.redToMove ? "红方走" : "黑方走";
        String title;
        if (session.mode == StudySession.Mode.ANALYSIS) title = "局面推演 · 第 " + game.plies() + " 手 · " + turn;
        else if (session.complete()) title = "已完成 · 独立一次答对 " + session.firstTry + " / " + session.attempted;
        else if (session.mode == StudySession.Mode.MATE) title = "第 " + (session.puzzle + 1) + " 题 · " + turn + " · 一步将死";
        else title = "猜谱 · 第 " + (game.plies() + 1) + " 手 · " + turn;
        status.setText(message.isEmpty() ? title : title + "\n" + message);
        if (session.mode != StudySession.Mode.ANALYSIS) {
            boolean canAnswer = !session.complete();
            hintButton.setEnabled(canAnswer);
            revealButton.setEnabled(canAnswer);
        }
        board.invalidate();
    }

    private void onPoint(int idx) {
        if (session.complete()) return;
        TapFlow.Step step = TapFlow.decide(board.selected(), idx, session.work.board);
        if (step.action == TapFlow.Action.SELECT) {
            board.select(step.from);
        } else if (step.action == TapFlow.Action.MOVE) {
            play(step.from * 90 + step.to);
        } else board.select(-1);
    }

    private void play(int move) {
        StudySession.Result result = session.play(move);
        if (session.mode == StudySession.Mode.MATE && result != StudySession.Result.ILLEGAL) {
            boolean solved = session.complete() && session.firstTry > 0;
            progress.edit().putString("mate." + session.puzzle, solved ? "已独立解出" : "待复习").apply();
        }
        String message = "";
        if (result == StudySession.Result.RETRY) {
            message = session.mode == StudySession.Mode.MATE ? "这步未能将死，请再试" : "棋谱采用了另一着，请再试";
        }
        render(message);
    }

    private void help(boolean reveal) {
        int answer = session.answer();
        if (answer < 0) return;
        session.assisted = true;
        if (session.mode == StudySession.Mode.MATE) progress.edit().putString("mate." + session.puzzle, "待复习").apply();
        if (reveal) {
            String move = Notation.san(session.work.board, answer / 90, answer % 90);
            play(answer);
            render("示范着法 " + move);
        } else {
            render("请走选中的棋子");
            board.select(answer / 90);
        }
    }

    private void chooseBranch() {
        GameTree game = session.work;
        if (game.cur.children.isEmpty()) { render("这个位置还没有记录变着"); return; }
        String[] labels = new String[game.cur.children.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = game.cur.children.get(i).san;
        new AlertDialog.Builder(activity).setTitle("继续哪条变着").setItems(labels, (d, i) -> {
            game.gotoNode(game.cur.children.get(i));
            render("");
        }).show();
    }

    private void save() {
        EditText name = new EditText(activity);
        name.setSingleLine();
        name.setText("推演-" + System.currentTimeMillis());
        name.selectAll();
        AlertDialog prompt = new AlertDialog.Builder(activity).setTitle("保存推演和变着").setView(name)
                .setNegativeButton("取消", null).setPositiveButton("保存", null).show();
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String filename = FileName.sanitize(name.getText().toString());
            if (filename == null) {
                name.requestFocus();
                name.setError("请输入棋谱名");
                return;
            }
            String data = session.work.export();
            prompt.dismiss();
            Files.runArchive(activity, () -> "已保存 " + GameArchive.save(Files.dir(activity), filename, data).getName());
        });
    }
}

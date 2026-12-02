package hsh.ou.zz;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;
import javafx.stage.*;
import java.io.File;
import java.util.List;
import java.nio.file.Path;

/** An independent study board. The main board can keep its cursor and engine state. */
public final class StudyWindow {
    private final StudySession session;
    private final Stage stage = new Stage();
    private final Canvas canvas = new Canvas();
    private final Label status = new Label();
    private final Button hint = new Button("提示起点"), reveal = new Button("演示答案");
    private final ComboBox<String> branches = new ComboBox<>();
    private final Button back = new Button("退一步");
    private boolean flipped;
    private int selected = -1;
    private static final StudyProgress progress = new StudyProgress(
            Path.of(System.getProperty("user.home"), ".xiangqi-studio", "training"));
    private boolean progressSaved = true;

    public static void analysis(Window owner, String fen, boolean flipped) {
        Board board = new Board();
        if (!board.fromFen(fen)) { message(owner, "起始局面无效"); return; }
        new StudyWindow(owner, StudySession.analysis(board), flipped);
    }

    public static void recall(Window owner, String fen, List<String> line, boolean red) {
        GameTree source = new GameTree();
        if (!source.board.fromFen(fen)) { message(owner, "棋谱起始局面无效"); return; }
        source.syncRoot();
        for (String uci : line) {
            if (!source.play(Notation.uciToPacked(uci))) { message(owner, "无法重放着法 " + uci); return; }
        }
        practice(owner, source, red);
    }

    private static void practice(Window owner, GameTree source, boolean red) {
        StudySession study = StudySession.recall(source, red);
        if (study.complete()) { message(owner, "这条变着没有所选一方的着法"); return; }
        new StudyWindow(owner, study, !red);
    }

    public static void puzzles(Window owner) {
        Dialog<Integer> chooser = new Dialog<>();
        chooser.initOwner(owner);
        chooser.setTitle("一步杀题库");
        ListView<String> list = new ListView<>();
        for (int i = 0; i < StudySession.PUZZLES; i++) {
            list.getItems().add("第 " + (i + 1) + " 题 · " + (i % 2 == 0 ? "红先" : "黑先")
                    + " · " + progress.get(i));
        }
        list.setPrefSize(290, 160);
        list.getSelectionModel().selectFirst();
        chooser.getDialogPane().setContent(list);
        ButtonType start = new ButtonType("开始", ButtonBar.ButtonData.OK_DONE);
        chooser.getDialogPane().getButtonTypes().addAll(start, ButtonType.CANCEL);
        chooser.setResultConverter(b -> b == start ? list.getSelectionModel().getSelectedIndex() : null);
        chooser.showAndWait().ifPresent(i -> new StudyWindow(owner, StudySession.mate(i), i % 2 != 0));
    }

    private StudyWindow(Window owner, StudySession study, boolean flipped) {
        this.session = study;
        this.flipped = flipped;
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle("棋谱研习");
        StackPane board = new StackPane(canvas);
        board.setMinSize(160, 180);
        canvas.widthProperty().bind(board.widthProperty());
        canvas.heightProperty().bind(board.heightProperty());
        canvas.widthProperty().addListener(o -> draw());
        canvas.heightProperty().addListener(o -> draw());
        canvas.setOnMouseClicked(e -> {
            double cell = spacing();
            int x = (int)Math.round((e.getX() - left()) / cell);
            int y = (int)Math.round((e.getY() - top()) / cell);
            if (x < 0 || x > 8 || y < 0 || y > 9 || session.complete()) return;
            int point = y * 9 + x;
            TapFlow.Step tap = TapFlow.decide(selected, this.flipped ? 89-point : point, session.work.board);
            switch (tap.action) {
                case MOVE -> play(tap.from * 90 + tap.to, "");
                case SELECT -> { selected = tap.from; draw(); }
                case CLEAR -> { selected = -1; draw(); }
            }
        });
        FlowPane actions = new FlowPane(8, 8);
        actions.setAlignment(Pos.CENTER_LEFT);
        if (study.mode == StudySession.Mode.ANALYSIS) {
            back.setOnAction(e -> { study.work.back(); refresh(""); });
            branches.setPromptText("续走变着");
            branches.setOnAction(e -> {
                int i = branches.getSelectionModel().getSelectedIndex();
                if (i >= 0 && i < study.work.cur.children.size()) {
                    study.work.gotoNode(study.work.cur.children.get(i)); refresh("");
                }
            });
            actions.getChildren().addAll(back, branches, button("执红猜谱", () -> practice(stage, study.work, true)),
                    button("执黑猜谱", () -> practice(stage, study.work, false)), button("另存手机棋谱", this::save));
        } else {
            hint.setOnAction(e -> help(false));
            reveal.setOnAction(e -> help(true));
            actions.getChildren().addAll(hint, reveal, button("重新练习", () -> { study.restart(); refresh(""); }));
            if (study.mode == StudySession.Mode.MATE)
                actions.getChildren().add(button("选题", () -> { stage.close(); puzzles(owner); }));
        }
        actions.getChildren().addAll(button("翻转棋盘", () -> { this.flipped = !this.flipped; draw(); }),
                button("关闭", stage::close));
        VBox controls = new VBox(6,status,actions);
        controls.setPadding(new Insets(10));
        BorderPane layout = new BorderPane(board);
        layout.setBottom(controls);
        stage.setScene(new Scene(layout, 590, 680));
        stage.setMinWidth(410); stage.setMinHeight(450);
        stage.show();
        refresh("");
    }

    private static Button button(String text, Runnable action) {
        Button button = new Button(text);
        button.setOnAction(e -> action.run());
        return button;
    }
    private static void message(Window owner, String text) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK);
        alert.initOwner(owner); alert.setHeaderText(null); alert.showAndWait();
    }
    private void help(boolean show) {
        int move = session.answer();
        if (move < 0) return;
        session.assisted = true;
        if (session.mode == StudySession.Mode.MATE) progressSaved = progress.put(session.puzzle, "待复习");
        if (show) play(move, "示范着法 " + Notation.san(session.work.board, move / 90, move % 90));
        else { refresh("请走标出的棋子"); selected = move / 90; draw(); }
    }
    private void play(int move, String detail) {
        StudySession.Result result = session.play(move);
        if (result == StudySession.Result.RETRY)
            detail = session.mode == StudySession.Mode.MATE ? "这步未能将死，请再试" : "棋谱采用了另一着，请再试";
        if (session.mode == StudySession.Mode.MATE && result != StudySession.Result.ILLEGAL)
            progressSaved = progress.put(session.puzzle, session.complete() && session.firstTry > 0 ? "已独立解出" : "待复习");
        refresh(detail);
    }
    private void refresh(String detail) {
        selected = -1;
        GameTree game = session.work;
        String title = switch (session.mode) {
            case ANALYSIS -> "局面推演 · 已走 " + game.plies() + " 手";
            case RECALL -> "猜谱 · 第 " + (game.plies() + 1) + " 手";
            case MATE -> "一步杀 · 第 " + (session.puzzle + 1) + " 题";
        };
        status.setText((session.complete() ? "已完成 · 独立一次答对 " + session.firstTry + " / " + session.attempted
                : title + (game.board.redToMove ? " · 红方走" : " · 黑方走")) + (detail.isEmpty() ? "" : "　" + detail)
                + (progressSaved ? "" : "　进度仅保留在本次运行"));
        hint.setDisable(session.complete()); reveal.setDisable(session.complete());
        if (session.mode == StudySession.Mode.ANALYSIS) {
            back.setDisable(game.cur.isRoot());
            branches.getSelectionModel().clearSelection();
            branches.getItems().setAll(game.cur.children.stream().map(n -> n.san).toList());
            branches.setDisable(branches.getItems().isEmpty());
        }
        draw();
    }
    private void save() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("保存推演和变着");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("手机棋谱", "*.hsh"));
        chooser.setInitialFileName("推演.hsh");
        File dest = chooser.showSaveDialog(stage);
        if (dest == null) return;
        try { HshManual.write(session.work, dest); refresh("已保存 " + dest.getName()); }
        catch (RuntimeException e) { message(stage, e.getMessage()); }
    }
    private double spacing() { return Math.max(1, Math.min(canvas.getWidth()/9.2, canvas.getHeight()/10.2)); }
    private double left() { return canvas.getWidth()/2 - 4*spacing(); }
    private double top() { return canvas.getHeight()/2 - 4.5*spacing(); }
    private void draw() {
        GraphicsContext g = canvas.getGraphicsContext2D();
        double c = spacing(), x = left(), y = top();
        g.setFill(Color.web("#eed6a6")); g.fillRect(0,0,canvas.getWidth(),canvas.getHeight());
        g.setStroke(Color.web("#795738")); g.setLineWidth(1);
        for (int row=0;row<10;row++) g.strokeLine(x,y+row*c,x+8*c,y+row*c);
        for (int col=0;col<9;col++) {
            double px=x+col*c;
            g.strokeLine(px,y,px,y+4*c); g.strokeLine(px,y+5*c,px,y+9*c);
            if (col==0 || col==8) g.strokeLine(px,y+4*c,px,y+5*c);
        }
        for (int row : new int[]{0,7}) {
            g.strokeLine(x+3*c,y+row*c,x+5*c,y+(row+2)*c);
            g.strokeLine(x+5*c,y+row*c,x+3*c,y+(row+2)*c);
        }
        g.setTextAlign(TextAlignment.CENTER); g.setTextBaseline(javafx.geometry.VPos.CENTER);
        g.setFill(Color.web("#785638")); g.setFont(Font.font("Microsoft YaHei",c*.31));
        g.fillText("楚 河",x+2*c,y+4.5*c); g.fillText("汉 界",x+6*c,y+4.5*c);
        g.setFont(Font.font("Microsoft YaHei",c*.53));
        for (int i=0;i<90;i++) {
            int p=session.work.board.sq[i];
            if (p==0) continue;
            int index=flipped ? 89-i : i;
            double px=x+(index%9)*c, py=y+(index/9)*c, radius=c*.424;
            g.setFill(i==selected ? Color.web("#ffda76") : Color.web("#fff2d4"));
            g.fillOval(px-radius,py-radius,2*radius,2*radius);
            g.setStroke(i==selected ? Color.DARKORANGE : Color.web("#815b38"));
            g.setLineWidth(i==selected ? 3 : 1.5); g.strokeOval(px-radius,py-radius,2*radius,2*radius);
            g.setFill(p>0 ? Color.FIREBRICK : Color.web("#26221d")); g.fillText(Board.pieceName(p),px,py);
        }
    }
}

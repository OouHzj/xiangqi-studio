import com.sojourners.chess.App;
import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.config.Properties;
import com.sojourners.chess.model.ManualRecord;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import javax.imageio.ImageIO;
import java.io.File;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Desktop GUI regression. Run against a built application JAR on a display. */
public class BoardLayoutSmoke {
    private static Stage stage;

    private static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(20, TimeUnit.SECONDS);
    }

    private static Node node(String id) { return stage.getScene().lookup("#" + id); }

    private static Bounds bounds(Node node) { return node.localToScene(node.getLayoutBounds()); }

    private static void require(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private static MenuItem item(Menu menu, String id) {
        for (MenuItem child : menu.getItems()) {
            if (id.equals(child.getId())) return child;
            if (child instanceof Menu nested) {
                MenuItem found = item(nested, id);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void select(String id, boolean selected) {
        MenuBar bar = (MenuBar) stage.getScene().getRoot().lookup(".menu-bar");
        MenuItem target = bar.getMenus().stream().map(menu -> item(menu, id))
                .filter(java.util.Objects::nonNull).findFirst().orElseThrow();
        if (target instanceof CheckMenuItem check) check.setSelected(selected);
        if (target instanceof RadioMenuItem radio) radio.setSelected(selected);
        target.fire();
    }

    private static double check(String name, boolean manual, boolean status) throws Exception {
        Thread.sleep(180); // Allow native resize events and the next layout pulse.
        return fx(() -> {
            var root = stage.getScene().getRoot();
            root.applyCss();
            root.layout();
            Bounds board = bounds(node("canvas"));
            Bounds pane = bounds(node("canvasPane"));
            Bounds split = bounds(node("splitPane"));
            Bounds analysis = bounds(((SplitPane) node("splitPane")).getItems().get(1));
            Node bar = node("statusToolBar");
            Node tree = node("chessManualPane");
            double bottom = status ? bounds(bar).getMinY() : pane.getMaxY();
            System.out.printf("%s scene=%.0fx%.0f board=(%.1f,%.1f %.0fx%.0f) pane=(%.1f,%.1f %.0fx%.0f) analysis=%.0f%n",
                    name, stage.getScene().getWidth(), stage.getScene().getHeight(),
                    board.getMinX(), board.getMinY(), board.getWidth(), board.getHeight(),
                    pane.getMinX(), pane.getMinY(), pane.getWidth(), pane.getHeight(), analysis.getWidth());
            require(tree.isManaged() == manual && tree.isVisible() == manual, "manual preference: " + name);
            require(bar.isVisible() == status, "status preference: " + name);
            require(board.getMinX() >= pane.getMinX() - 1 && board.getMinY() >= pane.getMinY() - 1
                    && board.getMaxX() <= pane.getMaxX() + 1 && board.getMaxY() <= bottom + 1,
                    "board cropped: " + name);
            require(board.getWidth() > 35 && analysis.getWidth() > 15 && split.getMaxX() <= stage.getScene().getWidth() + 1,
                    "window clipped a pane: " + name);
            require(Math.abs((board.getMinX() + board.getMaxX()) - (pane.getMinX() + pane.getMaxX())) <= 2,
                    "board is not centered: " + name);
            if (manual) require(bounds(tree).getMaxX() <= board.getMinX() + 1, "board overlaps manual");
            return board.getWidth();
        });
    }

    private static void resize(double width, double height) throws Exception {
        fx(() -> { stage.setWidth(width); stage.setHeight(height); return null; });
    }

    private static void clickSquare(int file, int row) {
        Canvas c = (Canvas) node("canvas");
        double step = c.getHeight() - c.getWidth();
        Point2D center = c.localToScene(c.getWidth()/2 + (file-4)*step, c.getHeight()/2 + (row-4.5)*step);
        Point2D local = c.sceneToLocal(center);
        c.getOnMouseClicked().handle(new MouseEvent(MouseEvent.MOUSE_CLICKED, local.getX(), local.getY(),
                center.getX(), center.getY(), MouseButton.PRIMARY, 1, false, false, false, false,
                false, false, false, false, false, true, null));
    }

    private static void checkMove(String expected) {
        TableView<?> moves = (TableView<?>) node("recordTable");
        var record = (ManualRecord) moves.getItems().getLast();
        require(expected.equals(record.getMove()), "expected " + expected + ", got " + record.getMove());
    }

    public static void main(String[] args) {
        try {
            boolean manual = args.length > 0 && Boolean.parseBoolean(args[0]);
            Platform.startup(() -> {});
            fx(() -> {
                Properties p = Properties.getInstance();
                p.setShowChessNotation(manual);
                p.setSimpleMode(false);
                p.setLinkShowInfo(true);
                p.setStepSound(false);
                p.setBookSwitch(false);
                p.setUseCloudBook(false);
                p.setBoardSize(ChessBoard.BoardSize.AUTOFIT_BOARD);
                p.setSplitPos(.64);
                p.setStageWidth(720);
                p.setStageHeight(720);
                stage = new Stage();
                new App().start(stage);
                return null;
            });
            System.out.println("Window output scale = " + fx(() -> stage.getOutputScaleX()));
            check("cold start", manual, true);
            if (!manual) fx(() -> { select("menuOfChessNotation", true); return null; });
            resize(722, 768);
            double narrow = check("narrow with manual", true, true);
            if (args.length > 1) fx(() -> {
                ImageIO.write(SwingFXUtils.fromFXImage(stage.getScene().snapshot(null), null), "png", new File(args[1]));
                return null;
            });
            fx(() -> { select("menuOfLargeBoard", true); return null; });
            check("oversized preset", true, true);
            fx(() -> { select("menuOfAutoFitBoard", true); select("menuOfSimpleMode", true); return null; });
            require(check("simple mode", false, true) > narrow, "board did not reclaim manual space");
            fx(() -> { select("menuOfSimpleMode", false); return null; });
            check("restore manual", true, true);
            fx(() -> { select("menuOfChessNotation", false); select("menuOfShowStatus", false); return null; });
            resize(1120, 430);
            check("short without status", false, false);
            fx(() -> { ((SplitPane)node("splitPane")).setDividerPosition(0, .26); return null; });
            resize(680, 600);
            check("drag divider", false, false);
            fx(() -> {
                clickSquare(0,9); clickSquare(0,8); checkMove("a0a1");
                ((Button)node("reverseButton")).fire();
                clickSquare(0,9); clickSquare(0,8); checkMove("i9i8");
                return null;
            });
            fx(() -> { ((SplitPane)node("splitPane")).setDividerPosition(0,.65); select("menuOfSmallBoard",true); return null; });
            resize(1240, 825);
            require(check("restore fixed size", false, false) == 448, "small preset not restored");
            fx(() -> { select("menuOfAutoFitBoard", true); stage.setMaximized(true); return null; });
            check("maximized", false, false);
            fx(() -> { stage.setMaximized(false); return null; });
            check("restored window", false, false);
            System.out.println("BOARD_LAYOUT_OK");
            System.exit(0);
        } catch (Throwable error) {
            error.printStackTrace();
            System.exit(1);
        }
    }
}

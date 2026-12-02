package hsh.ou.zz;

import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.stage.*;
import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class MobileBackup {
    private MobileBackup() {}

    public static void choose(Window owner, boolean restore) {
        FileChooser files = new FileChooser();
        File archive = null;
        List<File> games = null;
        if (restore) {
            files.setTitle("选择手机棋谱 ZIP 备份");
            files.getExtensionFilters().add(new FileChooser.ExtensionFilter("棋谱备份", "*.zip"));
            archive = files.showOpenDialog(owner);
            if (archive == null) return;
        } else {
            files.setTitle("选择要备份的手机兼容棋谱");
            files.getExtensionFilters().add(new FileChooser.ExtensionFilter("手机兼容棋谱", "*.hsh", "*.pgn"));
            games = files.showOpenMultipleDialog(owner);
            if (games == null || games.isEmpty()) return;
        }
        DirectoryChooser directories = new DirectoryChooser();
        directories.setTitle(restore ? "恢复到哪个棋谱目录" : "将 ZIP 保存到哪个目录");
        File dir = directories.showDialog(owner);
        if (dir == null) return;
        File input = archive;
        List<File> selected = games;
        Task<String> task = new Task<>() {
            @Override protected String call() throws IOException {
                if (restore) return "已恢复 " + GameArchive.restore(dir, input) + " 份棋谱到 " + dir;
                String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
                return "已保存 " + GameArchive.backup(dir, "棋谱-" + date + ".zip", selected);
            }
        };
        task.setOnSucceeded(e -> notify(owner, Alert.AlertType.INFORMATION, task.getValue()));
        task.setOnFailed(e -> notify(owner, Alert.AlertType.ERROR, task.getException().getMessage()));
        Thread.startVirtualThread(task);
    }
    private static void notify(Window owner, Alert.AlertType type, String detail) {
        Alert box = new Alert(type, detail, ButtonType.OK);
        box.initOwner(owner); box.setHeaderText(null); box.setTitle("棋谱备份"); box.show();
    }
}

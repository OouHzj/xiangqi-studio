package com.sojourners.chess.controller;

import com.sojourners.chess.App;
import com.sojourners.chess.config.Properties;
import com.sojourners.chess.domain.engine.EngineProbe;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.util.DialogUtils;
import com.sojourners.chess.util.PathUtils;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.util.Callback;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

public class EngineAddController {


    private Properties prop;

    @FXML
    private TextField pathText;

    @FXML
    private TextField nameText;

    @FXML
    private TextField protocolText;

    @FXML
    private ListView<Map.Entry<String, String>> optionsListView;

    public static EngineConfig ec;

    private LinkedHashMap<String, String> options;

    private final FxPublisher fx = FxPublisher.forFxThread();

    @FXML
    void selectButtonClick(ActionEvent e) {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setInitialDirectory(new File(PathUtils.getJarPath()));
        File file = fileChooser.showOpenDialog(App.getEngineAdd());
        if (file != null) {
            probeEngineFile(file);
        }
    }

    /**
     * 探测一个选好的引擎文件并把结果落回界面。
     *
     * <p>从 {@code selectButtonClick} 里分出来，是为了让这条异步链路能被测试驱动：
     * 原生文件选择框是模态的，脚本点不了；不留这个口子，"探测结果有没有回到 FX 线程"
     * 就只能靠人点一次，那等于没验。
     */
    void probeEngineFile(File file) {
        pathText.setText(file.getPath());
        nameText.setText(file.getName());
        // 探测改异步（BC-4）：旧写法在 FX 线程上连着睡两个 1 秒，每选一次引擎冻住界面约 2 秒。
        // 传进去的 map 由探测过程就地填，所以这里的赋值时机与旧实现一致。
        LinkedHashMap<String, String> detected = new LinkedHashMap<>();
        this.options = detected;
        EngineProbe.probe(file.getPath(), detected)
                .thenAccept(protocol -> fx.publish(() -> applyProbe(file, protocol)));
    }

    /** 探测结果的落地，全在 FX 线程上。 */
    private void applyProbe(File file, String protocol) {
        // 用户在这 2 秒里又换了文件：这次结果作废，别把上一个引擎的协议写进界面。
        if (options == null || !file.getPath().equals(pathText.getText())) {
            return;
        }
        if (protocol == null) {
            // BC-16：旧实现构造了 Alert 却从不 show，所以选了不是引擎的文件时毫无反馈，
            // 只是协议栏悄悄变空。这里改用本工程的统一入口（DialogUtils 内部就是
            // 同样的 Alert + showAndWait，另加 initOwner）。
            DialogUtils.showErrorDialog("提示", "无效的引擎文件");
        }
        protocolText.setText(protocol);
        showOptions();
    }

    private void showOptions() {
        optionsListView.getItems().clear();
        for (Map.Entry<String, String> entry : options.entrySet()) {
            optionsListView.getItems().add(entry);
        }
    }

    @FXML
    void cancelButtonClick(ActionEvent event) {
        App.closeEngineAdd();
    }

    @FXML
    void okButtonClick(ActionEvent event) {
        String protocol = protocolText.getText();
        if (!"uci".equals(protocol) && !"ucci".equals(protocol)) {
            // 同一个缺陷的第二处（BC-16）：这个提示同样从来没出现过。
            DialogUtils.showErrorDialog("提示", "引擎协议不正确");
            return;
        }
        if (ec == null) {
            // 添加引擎
            prop.getEngineConfigList().add(new EngineConfig(nameText.getText(), pathText.getText(), protocolText.getText(), options));
        } else {
            // 编辑引擎
            ec.setName(nameText.getText());
            ec.setPath(pathText.getText());
            ec.setProtocol(protocolText.getText());
            ec.setOptions(options);
        }
        App.closeEngineAdd();
    }

    public void initialize() {
        prop = Properties.getInstance();

        initListView();

        if (ec != null) {
            nameText.setText(ec.getName());
            pathText.setText(ec.getPath());
            protocolText.setText(ec.getProtocol());

            this.options = (LinkedHashMap<String, String>) ec.getOptions().clone();
            showOptions();
        }
    }

    private void initListView() {
        optionsListView.setSelectionModel(new MultipleSelectionModel<>() {
            private ObservableList emptyList = FXCollections.emptyObservableList();

            @Override
            public ObservableList<Integer> getSelectedIndices() {
                return emptyList;
            }

            @Override
            public ObservableList<Map.Entry<String, String>> getSelectedItems() {
                return emptyList;
            }

            @Override
            public void selectIndices(int i, int... ints) {

            }

            @Override
            public void selectAll() {

            }

            @Override
            public void selectFirst() {

            }

            @Override
            public void selectLast() {

            }

            @Override
            public void clearAndSelect(int i) {

            }

            @Override
            public void select(int i) {

            }

            @Override
            public void select(Map.Entry<String, String> stringStringEntry) {

            }

            @Override
            public void clearSelection(int i) {

            }

            @Override
            public void clearSelection() {

            }

            @Override
            public boolean isSelected(int i) {
                return false;
            }

            @Override
            public boolean isEmpty() {
                return true;
            }

            @Override
            public void selectPrevious() {

            }

            @Override
            public void selectNext() {

            }
        });
        optionsListView.setCellFactory(new Callback() {
            @Override
            public Object call(Object param) {
                ListCell<Map.Entry<String, String>> cell = new ListCell<>() {
                    @Override
                    protected void updateItem(Map.Entry<String, String> item, boolean bln) {
                        super.updateItem(item, bln);
                        if (!bln) {
                            HBox box = new HBox();

                            Label label = new Label();
                            label.setText(item.getKey());
                            label.setAlignment(Pos.CENTER_LEFT);
                            label.setPrefHeight(27);
                            label.setPrefWidth(155);
                            box.getChildren().add(label);

                            TextField input = new TextField();
                            input.setText(item.getValue());
                            input.setPrefWidth(230);
                            input.textProperty().addListener(new ChangeListener<String>() {
                                @Override
                                public void changed(ObservableValue<? extends String> observableValue, String s, String t1) {
                                    options.put(item.getKey(), t1);
                                }
                            });
                            box.getChildren().add(input);

                            setGraphic(box);
                        }
                    }
                };
                return cell;
            }

        });
    }
}

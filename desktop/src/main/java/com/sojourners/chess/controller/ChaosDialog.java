package com.sojourners.chess.controller;

import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosDecision;
import com.xiangqi.studio.shared.chaos.ChaosProfile;
import com.xiangqi.studio.shared.chaos.ChaosStats;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

/**
 * 乱走棋设置对话框。只负责收集参数，返回不可变 {@link ChaosConfig}。
 */
public final class ChaosDialog {

    private ChaosDialog() {
    }

    public static ChaosConfig show(Window owner, ChaosConfig current,
                                   ChaosStats stats, ChaosDecision last) {
        final ChaosConfig base = current == null
                ? ChaosConfig.builder(ChaosProfile.BALANCED).enabled(false).build()
                : current;

        Dialog<ChaosConfig> dialog = new Dialog<ChaosConfig>();
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("乱走棋 · 受控 Top-3");
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        CheckBox enabled = new CheckBox("启用乱走棋（关闭时只走引擎最优）");
        enabled.setSelected(base.enabled());

        ComboBox<String> profile = new ComboBox<String>();
        profile.getItems().addAll("稳健", "均衡", "狂野", "刺客", "防守", "自定义");
        profile.setValue(label(base.profile()));

        Spinner<Integer> topK = new Spinner<Integer>(2, 5, base.topK());
        topK.setEditable(true);

        Slider maxLoss = new Slider(0, 150, base.maxLossCp());
        maxLoss.setShowTickLabels(true);
        maxLoss.setShowTickMarks(true);
        maxLoss.setMajorTickUnit(50);
        maxLoss.setBlockIncrement(5);
        Label maxLossValue = new Label(base.maxLossCp() + " cp");

        Slider temperature = new Slider(1, 100, base.temperature());
        temperature.setShowTickLabels(true);
        temperature.setShowTickMarks(true);
        temperature.setMajorTickUnit(25);
        Label temperatureValue = new Label(String.format(java.util.Locale.US, "%.1f", base.temperature()));

        Slider bestFloor = new Slider(0, 100, base.bestFloor() * 100.0d);
        bestFloor.setShowTickLabels(true);
        bestFloor.setShowTickMarks(true);
        bestFloor.setMajorTickUnit(25);
        Label bestFloorValue = new Label(String.format(java.util.Locale.US, "%.0f%%", base.bestFloor() * 100.0d));

        CheckBox guard = new CheckBox("保守模式（非最优只在小损失内）");
        guard.setSelected(base.guard());
        CheckBox dynamic = new CheckBox("动态调温（领先更敢乱走）");
        dynamic.setSelected(base.dynamic());
        CheckBox openingBoost = new CheckBox("开局多样性");
        openingBoost.setSelected(base.openingBoost());
        CheckBox antiRepeat = new CheckBox("避免三次重复");
        antiRepeat.setSelected(base.antiRepeat());

        final long[] seed = {base.seed()};
        Label seedValue = new Label(Long.toString(seed[0]));
        Button seedButton = new Button("换种子");
        seedButton.setOnAction(e -> {
            seed[0] = System.nanoTime();
            seedValue.setText(Long.toString(seed[0]));
        });

        Label statsValue = new Label(stats == null ? "尚无统计" : stats.summary());
        statsValue.setWrapText(true);
        statsValue.setMaxWidth(360);
        Label lastValue = new Label(last == null ? "尚无选择" : last.describe());
        lastValue.setWrapText(true);
        lastValue.setMaxWidth(360);

        maxLoss.valueProperty().addListener((obs, o, n) ->
                maxLossValue.setText(((int) n.doubleValue()) + " cp"));
        temperature.valueProperty().addListener((obs, o, n) ->
                temperatureValue.setText(String.format(java.util.Locale.US, "%.1f", n.doubleValue())));
        bestFloor.valueProperty().addListener((obs, o, n) ->
                bestFloorValue.setText(String.format(java.util.Locale.US, "%.0f%%", n.doubleValue())));

        profile.valueProperty().addListener((obs, o, n) -> {
            ChaosProfile p = fromLabel(n);
            if (p != ChaosProfile.CUSTOM) {
                maxLoss.setValue(p.maxLossCp());
                temperature.setValue(p.temperature());
                bestFloor.setValue(p.bestFloor() * 100.0d);
                guard.setSelected(p.guard());
            }
        });

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(9);
        grid.setPadding(new Insets(16));
        int r = 0;
        grid.add(enabled, 0, r++, 3, 1);
        grid.add(new Label("人格"), 0, r);
        grid.add(profile, 1, r++, 2, 1);
        grid.add(new Label("同时算几路"), 0, r);
        grid.add(topK, 1, r++, 2, 1);
        grid.add(new Label("最大损失"), 0, r);
        grid.add(maxLoss, 1, r);
        grid.add(maxLossValue, 2, r++);
        grid.add(new Label("温度"), 0, r);
        grid.add(temperature, 1, r);
        grid.add(temperatureValue, 2, r++);
        grid.add(new Label("最优保底"), 0, r);
        grid.add(bestFloor, 1, r);
        grid.add(bestFloorValue, 2, r++);
        grid.add(guard, 0, r++, 3, 1);
        grid.add(dynamic, 0, r++, 3, 1);
        grid.add(openingBoost, 0, r++, 3, 1);
        grid.add(antiRepeat, 0, r++, 3, 1);
        grid.add(new Label("随机种子"), 0, r);
        grid.add(seedValue, 1, r);
        grid.add(seedButton, 2, r++);
        grid.add(new Label("本局统计"), 0, r);
        grid.add(statsValue, 1, r++, 2, 1);
        grid.add(new Label("上次选择"), 0, r);
        grid.add(lastValue, 1, r++, 2, 1);

        grid.setPrefWidth(540);
        grid.setMaxWidth(560);
        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(320);
        scroll.setPrefViewportWidth(540);
        scroll.setMaxWidth(580);
        dialog.getDialogPane().setContent(scroll);
        dialog.getDialogPane().setMinWidth(600);
        dialog.getDialogPane().setPrefWidth(620);
        dialog.getDialogPane().setMaxWidth(680);

        dialog.setResultConverter(bt -> {
            if (bt != ButtonType.OK) {
                return null;
            }
            ChaosProfile p = fromLabel(profile.getValue());
            return ChaosConfig.builder(p)
                    .enabled(enabled.isSelected())
                    .topK(topK.getValue())
                    .maxLossCp((int) maxLoss.getValue())
                    .temperature(temperature.getValue())
                    .bestFloor(bestFloor.getValue() / 100.0d)
                    .guard(guard.isSelected())
                    .dynamic(dynamic.isSelected())
                    .openingBoost(openingBoost.isSelected())
                    .antiRepeat(antiRepeat.isSelected())
                    .seed(seed[0])
                    .build();
        });

        return dialog.showAndWait().orElse(null);
    }

    public static String label(ChaosProfile p) {
        switch (p) {
            case STEADY:
                return "稳健";
            case WILD:
                return "狂野";
            case ASSASSIN:
                return "刺客";
            case FORTRESS:
                return "防守";
            case CUSTOM:
                return "自定义";
            case BALANCED:
            default:
                return "均衡";
        }
    }

    private static ChaosProfile fromLabel(String s) {
        if ("稳健".equals(s)) {
            return ChaosProfile.STEADY;
        }
        if ("狂野".equals(s)) {
            return ChaosProfile.WILD;
        }
        if ("刺客".equals(s)) {
            return ChaosProfile.ASSASSIN;
        }
        if ("防守".equals(s)) {
            return ChaosProfile.FORTRESS;
        }
        if ("自定义".equals(s)) {
            return ChaosProfile.CUSTOM;
        }
        return ChaosProfile.BALANCED;
    }
}

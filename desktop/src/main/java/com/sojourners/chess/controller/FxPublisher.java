package com.sojourners.chess.controller;

import java.util.function.Consumer;

/**
 * 往 FX 应用线程投递工作的唯一出入口。
 *
 * <p>现状是 5 处 {@code Platform.runLater} 直接散在 {@code Controller} 里，而
 * {@code Controller.showBookResults} 干脆没走 runLater 就在虚拟线程上改
 * {@code bookTable.getItems()}——JavaFX 的 ObservableList 被后台线程改，触发的是
 * 表格监听器在错误线程上跑，属随机崩溃一类。收口成单一入口后，这类漏网由
 * {@code FxThreadGuardTest} 从源码层面挡住。
 *
 * <p>executor 注入而不是直接写死 {@code Platform::runLater}，是为了让这条线程契约
 * 能在无头测试里验证（生产传 {@code Platform::runLater}，测试传捕获队列），不必启动
 * 工具包。
 *
 * <p>这里刻意<b>不</b>捕获投递异常。{@code Platform.runLater} 在工具包未启动/已退出时
 * 抛 {@code IllegalStateException}，旧代码同样是抛到调用它的引擎线程上；加一层静默
 * catch 只会把"UI 已经没了"这件事变成无声失败。
 */
public final class FxPublisher {

    private final Consumer<Runnable> executor;

    public FxPublisher(Consumer<Runnable> executor) {
        this.executor = executor;
    }

    /** 生产用的实例：把工作交给 FX 工具包排队。 */
    public static FxPublisher forFxThread() {
        return new FxPublisher(javafx.application.Platform::runLater);
    }

    /** 入队，不当场执行。返回后 fxWork 可能还没跑过。 */
    public void publish(Runnable fxWork) {
        executor.accept(fxWork);
    }
}

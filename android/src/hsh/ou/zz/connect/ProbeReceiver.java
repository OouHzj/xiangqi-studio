package hsh.ou.zz.connect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 诊断用广播：不经过任何点击，直接让无障碍服务在指定坐标发一次手势。
 *
 * <pre>
 * adb shell am broadcast -a hsh.ou.zz.PROBE --ei x 540 --ei y 1200
 * </pre>
 *
 * <p>为什么要它：天天象棋这类游戏会吞掉 {@code input tap}，连悬浮条自己的按钮都点不动，
 * 于是"用点击去触发一次手势"这个前提不成立。广播是唯一不依赖触摸的触发通道，
 * 用它才能干净地回答"目标 App 认不认无障碍手势"。第 695 轮加的。
 */
public class ProbeReceiver extends BroadcastReceiver {
    public static final String ACTION = "hsh.ou.zz.PROBE";

    @Override public void onReceive(Context c, Intent i) {
        if (i == null || !ACTION.equals(i.getAction())) return;
        String cmd = i.getStringExtra("cmd");
        // 第 803 轮：dump_book 不依赖连线服务，放在最前面，免得服务没起时被"连线没启动"挡掉
        if (cmd != null && "dump_book".equals(cmd)) { hsh.ou.zz.BookDump.run(c, null); return; }
        ConnectService svc = ConnectService.instance;
        if (cmd != null) {
            if (svc == null) {
                Log.w("XQdiag", "probe cmd=" + cmd + " 但连线没启动");
                return;
            }
            if ("calibrate_auto".equals(cmd)) { svc.autoCalibrate(); return; }
            if ("auto_on".equals(cmd)) {
                if (!svc.autoMove) {
                    svc.act("广播：自动走子开（走正规入口）");
                    svc.onToggleAuto();
                }
                return;
            }
            if ("auto_off".equals(cmd)) { if (svc.autoMove) svc.onToggleAuto(); return; }
            if ("once".equals(cmd)) { svc.onOnce(); return; }
            if ("test_move".equals(cmd)) { svc.testMoveOnce(); return; }
            if ("side".equals(cmd)) { svc.setOurSide(i.getStringExtra("v")); return; }
            if ("gesture".equals(cmd)) { svc.setGesture(i.getStringExtra("v")); return; }
            if ("auto_tune_global".equals(cmd)) { svc.autoTuneGlobal(); return; }
            if ("auto_tune".equals(cmd)) { svc.autoTune(); return; }
            if ("reset_lattice".equals(cmd)) { svc.resetLattice(); return; }
            // 第 803 轮：把当前局面的"库条目(uci+分数)"与"引擎候选(uci+分数)"直接打进日志，
            // 供 tools/score-consistency.ps1 按 UCI 精确对照（中文记谱可能有同列歧义）。
            if ("dump_engine".equals(cmd)) { svc.dumpEngine(6, 4000, i.getStringExtra("fen")); return; }
            if ("dump_book".equals(cmd)) { hsh.ou.zz.BookDump.run(c, svc); return; }
            if ("set_lattice".equals(cmd)) {
                svc.setLatticeFrom(i.getStringExtra("v"), i.getBooleanExtra("persist", true));
                return;
            }
            if ("learn_start".equals(cmd)) { svc.learnStart(); return; }
            if ("learn_frame".equals(cmd)) { svc.learnFrame(); return; }
            if ("skin".equals(cmd)) { svc.setConnectSkin(i.getStringExtra("id")); return; }
            if ("stop".equals(cmd)) { svc.stopSelf(); return; }
        }
        int x = i.getIntExtra("x", 540);
        int y = i.getIntExtra("y", 1200);
        int times = Math.max(1, Math.min(4, i.getIntExtra("times", 1)));
        String swipeSpec = i.getStringExtra("swipe");   // "x0,y0,x1,y1,ms"
        boolean on = AutoMoveService.isOn();
        if (swipeSpec != null) {
            String[] p = swipeSpec.split(",");
            if (p.length >= 4) {
                long ms = p.length >= 5 ? Long.parseLong(p[4].trim()) : 600L;
                boolean ok = AutoMoveService.swipe(Float.parseFloat(p[0].trim()),
                        Float.parseFloat(p[1].trim()), Float.parseFloat(p[2].trim()),
                        Float.parseFloat(p[3].trim()), ms);
                String line = "probeSwipe a11y=" + on + " spec=" + swipeSpec + " sent=" + ok
                        + " t=" + System.currentTimeMillis();
                Log.w("XQdiag", line);
                try {
                    java.io.File dir = c.getExternalFilesDir("games");
                    if (dir != null) {
                        java.io.FileWriter w = new java.io.FileWriter(new java.io.File(dir, "probe.log"), true);
                        w.write(line + "\n");
                        w.close();
                    }
                } catch (Throwable ignored) { }
                return;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < times; k++) {
            boolean ok = AutoMoveService.tap(x, y);
            sb.append(ok ? '1' : '0');
            try { Thread.sleep(220); } catch (InterruptedException ignored) { }
        }
        String line = "probeBroadcast a11y=" + on + " at " + x + "," + y
                + " times=" + times + " result=" + sb + " t=" + System.currentTimeMillis();
        Log.w("XQdiag", line);
        try {
            java.io.File dir = c.getExternalFilesDir("games");
            if (dir != null) {
                java.io.FileWriter w = new java.io.FileWriter(new java.io.File(dir, "probe.log"), true);
                w.write(line + "\n");
                w.close();
            }
        } catch (Throwable ignored) { }
    }
}

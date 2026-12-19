package com.tas.rootcheck;

import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;

import rikka.shizuku.Shizuku;

/**
 * 通过 Shizuku（以 adb shell / uid=2000 身份）执行命令。
 * 这里没有任何提权逻辑——只是把 shell 命令交给 Shizuku 执行并回收输出。
 */
final class Cmd {

    static boolean shizukuAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean granted() {
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 13.x 的 Shizuku api 将 newProcess 设为私有；这里用反射取得该能力，
     * 底层仍是 Shizuku 官方 binder，行为与公开 API 一致。
     */
    private static Process newShizukuProcess(String[] cmd) throws Exception {
        java.lang.reflect.Method m = Shizuku.class.getDeclaredMethod(
                "newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, cmd, null, null);
    }

    /** 执行一条 shell 命令（sh -c），返回合并输出。可能耗时，勿在主线程调用。 */
    static String run(String command) {
        StringBuilder out = new StringBuilder();
        Process proc = null;
        try {
            proc = newShizukuProcess(new String[]{"sh", "-c", command});
            final Process p = proc;
            // 先同步读 stderr 到结束，同时用线程读 stdout，避免管道缓冲阻塞
            Thread reader = new Thread(() -> {
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(p.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        synchronized (out) { out.append(line).append('\n'); }
                    }
                } catch (Throwable ignored) { }
            });
            reader.start();
            try (BufferedReader bre = new BufferedReader(
                    new InputStreamReader(p.getErrorStream(), "UTF-8"))) {
                String line;
                while ((line = bre.readLine()) != null) {
                    synchronized (out) { out.append(line).append('\n'); }
                }
            }
            reader.join();
            proc.waitFor();
        } catch (Throwable t) {
            synchronized (out) { out.append("[错误] ").append(t).append('\n'); }
        } finally {
            if (proc != null) proc.destroy();
        }
        return out.toString();
    }
}

package com.tas.rootcheck;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import rikka.shizuku.Shizuku;

/**
 * 「华子提权」控制端 —— 通过 Shizuku 以 shell 身份调用用户提供的现成素材。
 * 本 Activity 不含任何漏洞利用代码；所有提权二进制与脚本原样来自素材包。
 * 仅限自有设备安全研究使用。
 */
public class MainActivity extends Activity {

    private static final int REQ_SHIZUKU = 1001;
    private TextView log;
    private ScrollView scroller;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;

    private final Shizuku.OnRequestPermissionResultListener permListener =
            (requestCode, grantResult) -> {
                if (requestCode == REQ_SHIZUKU) {
                    boolean ok = grantResult == PackageManager.PERMISSION_GRANTED;
                    append(ok ? "[Shizuku] 授权成功" : "[Shizuku] 授权被拒绝", ok ? OK : WARN);
                    refreshHint();
                }
            };

    private static final int TXT = Color.rgb(232, 237, 245);
    private static final int MUTED = Color.rgb(139, 149, 167);
    private static final int OK = Color.rgb(52, 211, 153);
    private static final int WARN = Color.rgb(245, 158, 11);
    private static final int CMD = Color.rgb(34, 211, 238);
    private static final int ERR = Color.rgb(239, 68, 68);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Shizuku.addRequestPermissionResultListener(permListener);
        buildUi();
        append("设备: " + Build.MODEL + " · " + Build.VERSION.RELEASE, MUTED);
        append("提示: 需先安装并启动 Shizuku，然后授权给本 App。", MUTED);
        append("仅限自有设备安全研究 · 演示控制端", MUTED);
        refreshHint();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Shizuku.removeRequestPermissionResultListener(permListener);
    }

    private void buildUi() {
        int pad = dp(18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(13, 15, 20));
        root.setPadding(pad, dp(40), pad, pad);

        TextView title = new TextView(this);
        title.setText("华子提权");
        title.setTextSize(24);
        title.setTextColor(TXT);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(title);

        TextView device = new TextView(this);
        device.setText("Mate 40 Pro 5G专用\n一键 ROOT · HarmonyOS 4.2 · 5.10.43");
        device.setTextSize(17);
        device.setTextColor(TXT);
        device.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        device.setPadding(0, dp(18), 0, dp(8));
        root.addView(device);

        hint = new TextView(this);
        hint.setTextSize(13);
        hint.setTextColor(MUTED);
        hint.setPadding(0, 0, 0, dp(14));
        root.addView(hint);

        addButton(root, "① 释放素材 (assets → /data/local/tmp)", this::releaseAssets, gray());
        addButton(root, "② 环境检测", this::envCheck, gray());
        addButton(root, "安装 Magisk (live)", this::installMagisk, blue());
        addButton(root, "一键ROOT (调用素材包脚本)", this::oneKeyRoot, blueDark());
        addButton(root, "软重启 zygote", this::softRestart, green());

        log = new TextView(this);
        log.setTextSize(12);
        log.setTextColor(TXT);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        scroller = new ScrollView(this);
        scroller.setBackgroundColor(Color.rgb(11, 14, 19));
        scroller.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(18);
        scroller.setLayoutParams(lp);
        scroller.addView(log);
        root.addView(scroller);

        setContentView(root);
    }

    private TextView hint;

    private void refreshHint() {
        String s;
        if (!Cmd.shizukuAvailable()) {
            s = "通道状态: Shizuku 未运行（请先启动 Shizuku）";
        } else if (!Cmd.granted()) {
            s = "通道状态: Shizuku 已运行，点此授权 →";
            hint.setTextColor(WARN);
            hint.setOnClickListener(v -> Shizuku.requestPermission(REQ_SHIZUKU));
        } else {
            s = "通道状态: Shizuku 已授权 (shell uid=2000)";
            hint.setTextColor(OK);
            hint.setOnClickListener(null);
        }
        hint.setText(s);
        if (!Cmd.shizukuAvailable() || Cmd.granted()) hint.setTextColor(MUTED);
    }

    private void ensureShizuku(Runnable action) {
        if (!Cmd.shizukuAvailable()) {
            toast("请先安装并启动 Shizuku");
            return;
        }
        if (!Cmd.granted()) {
            toast("请先授权 Shizuku 给本 App");
            Shizuku.requestPermission(REQ_SHIZUKU);
            return;
        }
        action.run();
    }

    // ---------- 操作 ----------

    private void releaseAssets(View v) {
        ensureShizuku(() -> runTask("释放素材", () -> {
            String[] assets = {"nop43499-stock-current", "nop43499-stock-held-resume-871e",
                    "nop43499-su-v4", "nohslide", "su", "live_setup_noh.sh",
                    "magisk.apk", "busybox", "magisk-mount-private", "noh-resukisu.ko",
                    "onestep-noh.sh"};
            StringBuilder sb = new StringBuilder("mkdir -p /data/local/tmp\n");
            for (String a : assets) sb.append("cat /data/local/tmp/.")
                    .append(a).append(" > /data/local/tmp/").append(a)
                    .append(" 2>/dev/null || true\n");
            // 实际写文件用 shell heredoc 不可靠，改为先由 App 写字节到私有目录再 cp
            return writeAssetsToTmp(assets);
        }));
    }

    /** 把 assets 逐个写到 /data/local/tmp（通过 Shizuku 的可写临时目录）。 */
    private String writeAssetsToTmp(String[] assets) {
        StringBuilder res = new StringBuilder();
        String staged = "/data/local/tmp/.huazi-assets";
        Cmd.run("mkdir -p " + staged);
        for (String a : assets) {
            try {
                byte[] data = readAsset(a);
                // 写入 app 私有 files 目录，cp 到 tmp（shell 对两者可写）
                java.io.File f = new java.io.File(getFilesDir(), a);
                java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
                fos.write(data);
                fos.close();
                String r = Cmd.run("cp -f '" + f.getAbsolutePath() + "' /data/local/tmp/" + a +
                        " && chmod 0755 /data/local/tmp/" + a + " && echo OK:" + a);
                res.append(r.trim()).append('\n');
            } catch (Exception e) {
                res.append("[错误] ").append(a).append(": ").append(e.getMessage()).append('\n');
            }
        }
        res.append(Cmd.run("ls -l /data/local/tmp/ | grep -E 'nop43499|nohslide|su |magisk|busybox|live_setup|onestep' | head -20"));
        return res.toString();
    }

    private byte[] readAsset(String name) throws IOException {
        try (InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    private void envCheck(View v) {
        ensureShizuku(() -> runTask("环境检测", () ->
                Cmd.run("echo 'uid='$(id -u); echo 'selinux='$(getenforce); " +
                        "echo 'model='$(getprop ro.product.model); " +
                        "echo 'kernel='$(uname -r); " +
                        "echo 'build='$(getprop ro.build.version.incremental); " +
                        "echo '--- 素材 ---'; " +
                        "for f in nop43499-stock-current nop43499-su-v4 nohslide su live_setup_noh.sh magisk.apk busybox; do " +
                        "[ -s /data/local/tmp/$f ] && echo \"$f: 存在\" || echo \"$f: 缺失\"; done; " +
                        "echo '--- 现有 root ---'; " +
                        "( /debug_ramdisk/su -c id 2>/dev/null || /data/local/tmp/su -c id 2>/dev/null || echo '无 root' )")));
    }

    private void installMagisk(View v) {
        ensureShizuku(() -> runTask("安装 Magisk live", () ->
                Cmd.run("cd /data/local/tmp && ./su -c '/system/bin/sh /data/local/tmp/live_setup_noh.sh all' 2>&1")));
    }

    private void oneKeyRoot(View v) {
        ensureShizuku(() -> runTask("一键ROOT", () -> {
            String r = Cmd.run("sh /data/local/tmp/onestep-noh.sh 2>&1");
            refreshHint();
            return r;
        }));
    }

    private void softRestart(View v) {
        ensureShizuku(() -> runTask("软重启 zygote", () ->
                Cmd.run("echo 'stop zygote'; stop zygote; sleep 1; echo 'start zygote'; start zygote; " +
                        "sleep 2; echo 'zygote='$(getprop init.svc.zygote); " +
                        "( /debug_ramdisk/su -c id 2>/dev/null || /data/local/tmp/su -c id 2>/dev/null )")));
    }

    // ---------- 任务与日志 ----------

    private void runTask(String name, Task task) {
        if (busy) { toast("有任务正在执行"); return; }
        busy = true;
        append("===== " + name + " =====", CMD);
        new Thread(() -> {
            String result;
            try { result = task.run(); }
            catch (Throwable t) { result = "[异常] " + t; }
            final String out = result;
            ui.post(() -> {
                for (String line : out.split("\n")) append(line, TXT);
                append("===== 完成 =====", OK);
                busy = false;
            });
        }).start();
    }

    interface Task { String run(); }

    private void append(String text, int color) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        sb.append(text).append('\n');
        sb.setSpan(new android.text.style.ForegroundColorSpan(color), 0, sb.length(),
                android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        log.append(sb);
        scroller.post(() -> scroller.fullScroll(View.FOCUS_DOWN));
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private android.graphics.drawable.Drawable gray() { return btnBg(Color.rgb(58, 66, 82)); }
    private android.graphics.drawable.Drawable blue() { return btnBg(Color.rgb(59, 130, 246)); }
    private android.graphics.drawable.Drawable blueDark() { return btnBg(Color.rgb(29, 78, 216)); }
    private android.graphics.drawable.Drawable green() { return btnBg(Color.rgb(22, 163, 74)); }

    private android.graphics.drawable.Drawable btnBg(int color) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(14));
        return d;
    }

    private void addButton(LinearLayout parent, String text, View.OnClickListener l,
                           android.graphics.drawable.Drawable bg) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setAllCaps(false);
        b.setBackground(bg);
        b.setPadding(0, dp(14), 0, dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        parent.addView(b);
    }
}

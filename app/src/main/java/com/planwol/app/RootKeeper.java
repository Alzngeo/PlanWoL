package com.planwol.app;

import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Root-assisted persistence: whitelist the app from doze/app-ops limits and
 * install a boot-time watchdog that restarts the foreground service.
 *
 * <p>Everything here degrades to a readable status line when `su` is absent or
 * denied; no feature above depends on root.
 */
public final class RootKeeper {
    static final String SCRIPT_PATH = "/data/adb/service.d/99-wol-scheduler.sh";

    /** Watchdog restarts the foreground service when the app process is gone. */
    private static final String SCRIPT = String.join("\n",
            "#!/system/bin/sh",
            "# Installed by WOL Scheduler (com.planwol.app).",
            "PKG=com.planwol.app",
            "SVC=com.planwol.app/.WolService",
            "LOG=/data/adb/wolsched/watchdog.log",
            "mkdir -p /data/adb/wolsched",
            "echo \"$(date '+%Y-%m-%d %H:%M:%S') watchdog started\" >> \"$LOG\"",
            "while true; do",
            "  if ! pidof \"$PKG\" >/dev/null 2>&1; then",
            "    echo \"$(date '+%Y-%m-%d %H:%M:%S') app down, restart service\" >> \"$LOG\"",
            "    am start-foreground-service -n \"$SVC\" >/dev/null 2>&1",
            "  fi",
            "  sleep 30",
            "done",
            "");

    private RootKeeper() {}

    public static boolean hasRoot() {
        try {
            return run("id").contains("uid=0");
        } catch (Exception error) {
            return false;
        }
    }

    public static boolean watchdogInstalled() {
        try {
            return run("test -f " + SCRIPT_PATH + " && echo installed").contains("installed");
        } catch (Exception error) {
            return false;
        }
    }

    /** Removes the watchdog script when the user disables root mode. */
    public static void removeWatchdog() {
        try {
            run("rm -f " + SCRIPT_PATH);
        } catch (Exception ignored) {
            // Best effort only.
        }
    }

    /** Runs the one-time setup and returns a short report for the UI. */
    public static String provision(Context context) {
        StringBuilder report = new StringBuilder();
        try {
            if (!hasRoot()) return "未获得 root：su 不存在或被拒绝";
            report.append(run("dumpsys deviceidle whitelist +com.planwol.app")).append('\n');
            report.append(run("cmd appops set com.planwol.app RUN_IN_BACKGROUND allow")).append('\n');
            report.append(run("cmd appops set com.planwol.app RUN_ANY_IN_BACKGROUND allow")).append('\n');
            report.append(run("cmd appops set com.planwol.app WAKE_LOCK allow")).append('\n');
            report.append(run("am set-standby-bucket com.planwol.app active")).append('\n');
            String encoded = Base64.encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            report.append(run("mkdir -p /data/adb/service.d /data/adb/wolsched")).append('\n');
            report.append(run("echo '" + encoded + "' | base64 -d > " + SCRIPT_PATH)).append('\n');
            report.append(run("chmod 755 " + SCRIPT_PATH)).append('\n');
            report.append(run("test -f " + SCRIPT_PATH + " && echo watchdog-installed"));
            return report.toString().trim();
        } catch (Exception error) {
            return "失败：" + error.getMessage();
        }
    }

    private static String run(String command) throws Exception {
        Process process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
        String output = read(process.getInputStream()) + read(process.getErrorStream());
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroy();
            return output + " (timeout)";
        }
        return output;
    }

    private static String read(InputStream stream) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int count;
        while ((count = stream.read(chunk)) > 0) buffer.write(chunk, 0, count);
        return buffer.toString("UTF-8");
    }
}

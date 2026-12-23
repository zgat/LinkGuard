// SPDX-License-Identifier: GPL-3.0-only
package guard;

import android.app.ActivityManager;
import android.app.IActivityController;
import android.app.TaskStackListener;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.IBinder;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only the framework methods provided to the shell on the tested ROM are used. */
final class Platform {
    final Context context;
    final String home;
    final ActivityManager am;
    private final Object binder, tasks;
    private final Class<?> manager, taskManager, listener;
    private final java.lang.reflect.Field user;
    private static final Pattern HANDLE = Pattern.compile("^\\s*mController=([^\\s,]+).*");

    static final String APP = "local.linkguard.app";
    static final String CONFIRM = APP + ".Confirm";
    static final String CONFIRMING = "@confirmation";
    Platform(Context client) throws Exception {
        // The user service runs in an app_process, outside normal Zygote initialization.
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            Class<?> memory=Class.forName("com.android.internal.os.ApplicationSharedMemory");
            try { memory.getMethod("getInstance").invoke(null); }
            catch (java.lang.reflect.InvocationTargetException e) {
                if (!(e.getCause() instanceof IllegalStateException)) throw e;
                memory.getMethod("setInstance",memory).invoke(null,memory.getMethod("create").invoke(null));
            }
        }
        // Start with ActivityThread's system context. A client context can carry the
        // regular app's attribution into calls made by the shell UID.
        Class<?> at=Class.forName("android.app.ActivityThread");
        Object thread=at.getMethod("currentActivityThread").invoke(null);
        Context system=(Context)at.getMethod("getSystemContext").invoke(thread);
        context = system.createPackageContext("com.android.shell", 0);
        am = context.getSystemService(ActivityManager.class);
        binder = ActivityManager.class.getMethod("getService").invoke(null);
        manager = Class.forName("android.app.IActivityManager");
        tasks = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
        taskManager = Class.forName("android.app.IActivityTaskManager");
        listener = Class.forName("android.app.ITaskStackListener");
        user = ActivityManager.RunningTaskInfo.class.getField("userId");
        ResolveInfo r = context.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        if (r == null || r.activityInfo == null) throw new IllegalStateException("home");
        home = r.activityInfo.packageName;
    }

    Set<String> systemApps() {
        HashSet<String> s = new HashSet<>();
        for (ApplicationInfo info : context.getPackageManager().getInstalledApplications(0)) {
            if ((info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                    || info.uid < 10000) s.add(info.packageName);
        }
        if (!s.contains("android") || !s.contains("com.android.settings"))
            throw new IllegalStateException("incomplete system package list");
        return s;
    }
    @SuppressWarnings("deprecation")
    String front() throws Exception {
        List<ActivityManager.RunningTaskInfo> list = am.getRunningTasks(1);
        if (list.isEmpty()) return null;
        ActivityManager.RunningTaskInfo t = list.get(0);
        if (user.getInt(t) != 0 || t.topActivity == null) return null;
        if (APP.equals(t.topActivity.getPackageName()) && CONFIRM.equals(t.topActivity.getClassName()))
            return CONFIRMING;
        return t.topActivity.getPackageName();
    }
    void observe(TaskStackListener l, boolean add) throws Exception {
        taskManager.getMethod(add ? "registerTaskStackListener" : "unregisterTaskStackListener",
                listener).invoke(tasks, l);
    }
    void setController(IActivityController ctrl) throws Exception {
        manager.getMethod("setActivityController", IActivityController.class, boolean.class)
                .invoke(binder, ctrl, false);
    }
    // Always an explicit launch of our own activity. The incoming Intent, URL and extras
    // are never sent to the app or launched with shell privileges.
    void confirm(String from, String to, IBinder reply, long until) throws Exception {
        Bundle b = new Bundle();
        b.putBinder("reply", reply);
        b.putLong("until", until);
        b.putString("from", label(from));
        b.putString("to", label(to));
        b.putString("pkg", to);
        Intent prompt = new Intent().setClassName(APP, CONFIRM).putExtras(b)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                        | Intent.FLAG_ACTIVITY_NO_HISTORY | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        java.lang.reflect.Method start = taskManager.getMethod("startActivity",
                Class.forName("android.app.IApplicationThread"),String.class,String.class,
                Intent.class,String.class,IBinder.class,String.class,int.class,int.class,
                Class.forName("android.app.ProfilerInfo"),Bundle.class);
        int code = (Integer) start.invoke(tasks, null, "com.android.shell", null, prompt, null,
                null, null, 0, 0, null, null);
        if (code < 0 || code >= 100) throw new IllegalStateException("launch failed");
    }
    // The setter has no compare-and-swap. Never knowingly replace an existing controller.
    static String controller() throws Exception {
        Process proc = new ProcessBuilder("/system/bin/dumpsys", "-t", "4", "activity", "processes")
                .redirectErrorStream(true).start();
        String found = "none";
        boolean header = false, ended = false, error = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("ACTIVITY MANAGER RUNNING PROCESSES")) header = true;
                if (line.contains("mBooted=") || line.contains("mProcessesReady=")
                        || line.contains("mLastMemoryLevel=")) ended = true;
                if (line.contains("DUMP TIMEOUT") || line.contains("Permission Denial:")) error = true;
                if (line.contains("mController=")) {
                    Matcher m = HANDLE.matcher(line);
                    if (!m.matches() || !found.equals("none")) error = true;
                    else if (!m.group(1).equals("null")) found = m.group(1);
                }
            }
        }
        if (proc.waitFor() != 0 || error || !header || !ended)
            throw new IllegalStateException("controller status unavailable");
        return found;
    }
    String label(String pkg) {
        switch (pkg) {
            case Policy.STOCK: return "系统浏览器";
            case Policy.CHROME: return "Chrome";
            case Policy.EDGE: return "Microsoft Edge";
            case "com.xunlei.downloadprovider": return "迅雷";
            case "com.jingdong.app.mall": return "京东";
            case "com.hamondev.shevery": return "Shevery";
            case APP: return "跳转管家";
            default:
                try {
                    PackageManager pm = context.getPackageManager();
                    String name = pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString()
                            .replaceAll("[\\p{Cc}\\p{Cf}]", "").trim();
                    if (!name.isEmpty() && name.length() <= 40) return name;
                } catch (Exception ignored) {}
                return pkg;
        }
    }
}

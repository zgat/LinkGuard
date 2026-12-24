// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.util.Pair;
import android.view.InputWindowHandle;
import android.view.WindowManager;
import android.window.WindowInfosListener;

/** Optional shell-side signal. No window names, input events or notifications are read. */
final class ShadeObserver extends WindowInfosListener implements AutoCloseable {
    private final ShadeState state;
    private final ShadeState.Filter filter;
    private boolean stopped, received;

    static AutoCloseable listen(Context context,ShadeState state) throws Exception {
        if (context.checkSelfPermission("android.permission.ACCESS_SURFACE_FLINGER")
                != PackageManager.PERMISSION_GRANTED) return null;
        int uid = context.getPackageManager().getApplicationInfo("com.android.systemui",0).uid;
        int type = WindowManager.LayoutParams.class.getField("TYPE_NOTIFICATION_SHADE").getInt(null);
        Class<?> flags = Class.forName("android.os.InputConfig");
        int excluded = flags.getField("NO_INPUT_CHANNEL").getInt(null)
                | flags.getField("NOT_VISIBLE").getInt(null)
                | flags.getField("NOT_FOCUSABLE").getInt(null)
                | flags.getField("NOT_TOUCHABLE").getInt(null);
        try { excluded |= flags.getField("CLONE").getInt(null); }
        catch (NoSuchFieldException olderPlatform) { /* Added in Android 14. */ }
        ShadeObserver watcher = new ShadeObserver(state,new ShadeState.Filter(uid,type,excluded));
        Pair<InputWindowHandle[],DisplayInfo[]> initial = watcher.register();
        // A callback can arrive before register() returns. Never overwrite it with
        // an older snapshot. Do not hold the callback lock during a Binder call.
        if (initial!=null) watcher.inspect(initial.first,true);
        return watcher;
    }
    private ShadeObserver(ShadeState state,ShadeState.Filter filter) {
        this.state = state;
        this.filter = filter;
    }
    @Override public void onWindowInfosChanged(InputWindowHandle[] windows,DisplayInfo[] displays) {
        inspect(windows,false);
    }
    private synchronized void inspect(InputWindowHandle[] windows,boolean initial) {
        if (stopped || (initial && received)) return;
        received = true;
        try {
            if (windows==null || windows.length==0) {
                state.reset();
                return;
            }
            boolean expanded = false;
            for (InputWindowHandle w:windows) {
                if (w!=null && filter.matches(w.displayId,w.ownerUid,w.layoutParamsType,w.inputConfig)) {
                    expanded = true;
                    break;
                }
            }
            state.update(expanded,SystemClock.elapsedRealtime());
        } catch (RuntimeException | LinkageError unsupported) {
            stopped = true;
            state.reset();
        }
    }
    @Override public void close() {
        synchronized (this) {
            stopped = true;
            state.reset();
        }
        unregister();
    }
}

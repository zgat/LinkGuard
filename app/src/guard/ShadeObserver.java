// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Pair;
import android.view.InputWindowHandle;
import android.view.WindowManager;
import android.window.WindowInfosListener;

/** Optional signal for both backends. No window names, input events or notifications are read. */
final class ShadeObserver extends WindowInfosListener implements AutoCloseable {
    private final ShadeState state;
    private final ShadeState.Filter filter;
    private final Rect bounds = new Rect();
    private final RectF logical = new RectF();
    private boolean geometrySupported = true;
    private boolean stopped, received;

    static AutoCloseable listen(Context context,ShadeState state) throws Exception {
        if (context.checkSelfPermission("android.permission.ACCESS_SURFACE_FLINGER")
                != PackageManager.PERMISSION_GRANTED) return null;
        int uid = context.getPackageManager().getApplicationInfo("com.android.systemui",0).uid;
        int type = WindowManager.LayoutParams.class.getField("TYPE_NOTIFICATION_SHADE").getInt(null);
        int subPanel = -1;
        try { subPanel = WindowManager.LayoutParams.class.getField("TYPE_STATUS_BAR_SUB_PANEL").getInt(null); }
        catch (ReflectiveOperationException | SecurityException unsupported) { /* Optional surface. */ }
        Class<?> flags = Class.forName("android.os.InputConfig");
        int excluded = flags.getField("NO_INPUT_CHANNEL").getInt(null)
                | flags.getField("NOT_VISIBLE").getInt(null)
                | flags.getField("NOT_TOUCHABLE").getInt(null);
        try { excluded |= flags.getField("CLONE").getInt(null); }
        catch (NoSuchFieldException olderPlatform) { /* Added in Android 14. */ }
        int nonFocus = flags.getField("NOT_FOCUSABLE").getInt(null);
        int banner = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        ShadeObserver watcher = new ShadeObserver(state,new ShadeState.Filter(uid,type,subPanel,excluded,nonFocus,banner));
        Pair<InputWindowHandle[],DisplayInfo[]> initial = watcher.register();
        // A callback can arrive before register() returns. Never overwrite it with
        // an older snapshot. Do not hold the callback lock during a Binder call.
        if (initial!=null) watcher.inspect(initial.first,initial.second,true);
        return watcher;
    }
    private ShadeObserver(ShadeState state,ShadeState.Filter filter) {
        this.state = state;
        this.filter = filter;
    }
    @Override public void onWindowInfosChanged(InputWindowHandle[] windows,DisplayInfo[] displays) {
        inspect(windows,displays,false);
    }
    private synchronized void inspect(InputWindowHandle[] windows,DisplayInfo[] displays,boolean initial) {
        if (stopped || (initial && received)) return;
        received = true;
        try {
            if (windows==null || windows.length==0) {
                state.reset();
                return;
            }
            ShadeState.Surface best = ShadeState.Surface.NONE;
            for (InputWindowHandle w:windows) {
                if (w==null || w.ownerUid!=filter.ownerUid) continue;
                ShadeState.Surface hit = filter.match(w.displayId,w.ownerUid,w.layoutParamsType,
                        w.inputConfig,layout(w));
                if (best==ShadeState.Surface.NONE && hit==ShadeState.Surface.NONE && compact(w,displays))
                    hit = ShadeState.Surface.AUXILIARY;
                if (hit.ordinal()>best.ordinal()) best = hit;
                if (best==ShadeState.Surface.PANEL) break;
            }
            state.update(best,filter.ownerUid,SystemClock.elapsedRealtime());
        } catch (RuntimeException | LinkageError unsupported) {
            stopped = true;
            state.reset();
        }
    }
    private boolean compact(InputWindowHandle w,DisplayInfo[] displays) {
        if (!geometrySupported || displays==null
                || w.layoutParamsType<WindowManager.LayoutParams.FIRST_SYSTEM_WINDOW
                || w.layoutParamsType>WindowManager.LayoutParams.LAST_SYSTEM_WINDOW
                || !filter.overlay(w.displayId,w.ownerUid,w.inputConfig)) return false;
        try {
            // Use the bounds of the window's input region, never a touch event.
            // The display transform accounts for either landscape orientation.
            if (w.touchableRegion==null || !w.touchableRegion.getBounds(bounds)) return false;
            for (DisplayInfo display:displays) {
                if (display==null || display.mDisplayId!=w.displayId
                        || display.mLogicalSize==null || display.mTransform==null) continue;
                logical.set(bounds);
                display.mTransform.mapRect(logical);
                return ShadeState.Filter.compact(display.mLogicalSize.getWidth(),display.mLogicalSize.getHeight(),
                        logical.left,logical.top,logical.right,logical.bottom);
            }
        } catch (LinkageError unsupported) {
            geometrySupported=false;
        } catch (RuntimeException invalidSnapshot) { /* Keep standard detection active. */ }
        return false;
    }
    private static int layout(InputWindowHandle w) {
        try { return w.layoutParamsFlags; }
        catch (LinkageError noFlags) { return 0; } // Keep pull-down detection on older systems.
    }
    @Override public void close() {
        synchronized (this) {
            stopped = true;
            state.reset();
        }
        unregister();
    }
}

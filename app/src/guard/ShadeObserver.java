// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Pair;
import android.view.InputWindowHandle;
import android.view.WindowManager;
import android.window.WindowInfosListener;

/** Optional window metadata for both backends. No clipboard, touch or notification contents. */
final class ShadeObserver extends WindowInfosListener implements AutoCloseable {
    private final ShadeState state;
    private final ShadeState.Filter filter;
    private final ToolPanel.Owners tools;
    private final Rect bounds = new Rect();
    private final RectF logical = new RectF();
    private boolean geometrySupported = true;
    private boolean stopped, received;

    static AutoCloseable listen(Context context,ShadeState state) throws Exception {
        if (context.checkSelfPermission("android.permission.ACCESS_SURFACE_FLINGER")
                != PackageManager.PERMISSION_GRANTED) return null;
        PackageManager pm = context.getPackageManager();
        int uid = pm.getApplicationInfo("com.android.systemui",0).uid;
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
        int trusted=0;
        try { trusted=flags.getField("TRUSTED_OVERLAY").getInt(null); }
        catch (ReflectiveOperationException | SecurityException unsupported) { /* Keep notifications working. */ }
        ToolPanel.Owners tools = new ToolPanel.Owners(toolUid(pm,ToolPanel.SIDEBAR),
                toolUid(pm,ToolPanel.GAMES),toolUid(pm,ToolPanel.METIS),trusted,excluded);
        ShadeObserver watcher = new ShadeObserver(state,
                new ShadeState.Filter(uid,type,subPanel,excluded,nonFocus,banner),tools);
        Pair<InputWindowHandle[],DisplayInfo[]> initial = watcher.register();
        // A callback can arrive before register() returns. Never overwrite it with
        // an older snapshot. Do not hold the callback lock during a Binder call.
        if (initial!=null) watcher.inspect(initial.first,initial.second,true);
        return watcher;
    }
    // A package name, a shared system UID or an arbitrary overlay is insufficient.
    // All package queries happen once at registration, outside launch callbacks.
    private static int toolUid(PackageManager pm,String name) {
        try {
            ApplicationInfo info=pm.getApplicationInfo(name,0);
            if (!info.enabled || (info.flags & (ApplicationInfo.FLAG_SYSTEM
                    | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))==0) return ToolPanel.NONE;
            String[] packages=pm.getPackagesForUid(info.uid);
            if (packages!=null && packages.length==1 && name.equals(packages[0])) return info.uid;
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // Each optional tool may be absent or disabled independently.
        }
        return ToolPanel.NONE;
    }
    private ShadeObserver(ShadeState state,ShadeState.Filter filter,ToolPanel.Owners tools) {
        this.state = state;
        this.filter = filter;
        this.tools = tools;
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
            int toolUid=ToolPanel.NONE, linkUid=ToolPanel.NONE;
            for (InputWindowHandle w:windows) {
                if (w==null) continue;
                if (w.ownerUid!=filter.ownerUid) {
                    if (tools.matches(w.displayId,w.ownerUid,w.layoutParamsType,w.inputConfig)
                            && expandedTool(w,displays)) {
                        if (toolUid==ToolPanel.NONE) toolUid=w.ownerUid;
                        else if (toolUid!=w.ownerUid) toolUid=ToolPanel.AMBIGUOUS;
                    }
                    continue;
                }
                ShadeState.Surface hit = filter.match(w.displayId,w.ownerUid,w.layoutParamsType,
                        w.inputConfig,layout(w));
                // System UI renders the card, but Metis launches the selected link.
                // Keep it separate from banners even with the banner option enabled.
                if (hit==ShadeState.Surface.AUXILIARY) {
                    int source=linkSource(w);
                    if (source!=ToolPanel.NONE) {
                        linkUid=source;
                        continue;
                    }
                }
                if (best==ShadeState.Surface.NONE && hit==ShadeState.Surface.NONE && compact(w,displays))
                    hit = ShadeState.Surface.AUXILIARY;
                if (hit.ordinal()>best.ordinal()) best = hit;
            }
            state.update(best,filter.ownerUid,toolUid,linkUid,SystemClock.elapsedRealtime());
        } catch (RuntimeException | LinkageError unsupported) {
            stopped = true;
            state.reset();
        }
    }
    private int linkSource(InputWindowHandle w) {
        try {
            if (w.touchableRegion!=null && w.touchableRegion.getBounds(bounds))
                return tools.linkSource(w.inputConfig,w.name);
        } catch (LinkageError | RuntimeException unsupported) { /* Other surfaces still work. */ }
        return ToolPanel.NONE;
    }
    private boolean expandedTool(InputWindowHandle w,DisplayInfo[] displays) {
        if (displays==null) return false;
        try {
            if (w.touchableRegion==null || !w.touchableRegion.getBounds(bounds)) return false;
            for (DisplayInfo display:displays) {
                if (display==null || display.mDisplayId!=w.displayId || display.mLogicalSize==null) continue;
                return ToolPanel.expanded(bounds.width(),bounds.height(),display.mLogicalSize.getWidth(),
                        display.mLogicalSize.getHeight());
            }
        } catch (RuntimeException | LinkageError unsupported) { /* No panel exception. */ }
        return false;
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

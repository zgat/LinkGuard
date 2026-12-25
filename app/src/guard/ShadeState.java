// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

/** A system shortcut can launch on either side of the window disappearing. */
final class ShadeState {
    static final long COLLAPSE_MS = 350L;
    static final long BANNER_FALLBACK_MS = 10000L;
    // Ordered by precedence when several System UI windows overlap.
    enum Surface { NONE, AUXILIARY, BANNER, PANEL, TOOL }

    // Match the system owner and type, never an app-controlled window title.
    static final class Filter {
        final int ownerUid;
        private final int shadeType, subPanelType, excludedFlags, notFocusable, bannerFlags;
        Filter(int uid,int type,int subPanel,int excluded,int nonFocus,int banner) {
            ownerUid=uid;
            shadeType=type;
            subPanelType=subPanel;
            excludedFlags=excluded;
            notFocusable=nonFocus;
            bannerFlags=banner;
        }
        boolean eligible(int display,int uid,int input) {
            return display==0 && uid==ownerUid && (input & excludedFlags)==0;
        }
        boolean overlay(int display,int uid,int input) {
            return eligible(display,uid,input) && (input & notFocusable)!=0;
        }
        Surface match(int display,int uid,int type,int input,int layout) {
            if (!eligible(display,uid,input)) return Surface.NONE;
            if ((input & notFocusable)==0) return type==shadeType ? Surface.PANEL : Surface.NONE;
            // A heads-up window leaves the app focused and accepts touches only
            // in its own region. A non-focusable window alone is insufficient.
            if ((layout & bannerFlags)!=bannerFlags) return Surface.NONE;
            if (type==shadeType) return Surface.BANNER;
            return subPanelType>0 && type==subPanelType ? Surface.AUXILIARY : Surface.NONE;
        }
        // Some devices use a compact, independent overlay in full-screen video.
        // This geometry is only a hint and also requires System UI attribution.
        static boolean compact(int width,int height,float left,float top,float right,float bottom) {
            float w=right-left, h=bottom-top;
            return width>0 && height>0 && left>0 && right<width && top>=0
                    && top<=height/6f && bottom<=height/3f && h>=height/40f
                    && w>=width/6f && w>=2*h && Math.abs(left+right-width)<=width/5f;
        }
    }
    private boolean interactive, visible, armed, available;
    private final ToolPanel tools = new ToolPanel();
    private final ToolPanel linkCard = new ToolPanel();
    private Surface last=Surface.NONE;
    private int ownerUid;
    private long shownAt, deadline;

    synchronized void interactive(boolean value) {
        interactive = value;
        if (!value) cancel();
    }
    void update(Surface surface,int uid,long now) {
        update(surface,uid,ToolPanel.NONE,now);
    }
    void update(Surface surface,int uid,int toolUid,long now) {
        update(surface,uid,toolUid,ToolPanel.NONE,now);
    }
    synchronized void update(Surface surface,int uid,int toolUid,int linkUid,long now) {
        available = true;
        tools.update(toolUid,interactive,now);
        linkCard.update(linkUid,interactive,now);
        ownerUid = uid;
        if (surface==Surface.NONE) {
            if (visible) deadline = now + COLLAPSE_MS;
            visible = false;
            return;
        }
        if (!visible) {
            armed = interactive;
            shownAt = now;
        }
        // Repeated snapshots and focus changes during an animation are one
        // appearance. They must not renew an allowance that was already used.
        visible = true;
        last = surface;
    }
    synchronized boolean available() { return available; }
    synchronized void cancel() {
        armed = false;
        tools.cancel();
        linkCard.cancel();
    }
    synchronized Surface consume(long now,int workUid,boolean allowBanners,boolean followUp,Policy.Request r) {
        if (tools.consume(now,workUid,r.launcherShortcut(),followUp)
                || linkCard.consumeLink(now,workUid,r,followUp)) {
            cancel();
            return Surface.TOOL;
        }
        if (!armed || now<shownAt || (!visible && now>=deadline)) return Surface.NONE;
        if (last!=Surface.PANEL) {
            if (!allowBanners) return Surface.NONE;
            // Work attribution is optional and cannot authorize a launch by
            // itself. Do not spend a banner pass on a known unrelated app.
            if (workUid>=0 && workUid!=ownerUid) return Surface.NONE;
            if (workUid<0 && (last==Surface.AUXILIARY || followUp
                    || now-shownAt>=BANNER_FALLBACK_MS)) return Surface.NONE;
        }
        cancel();
        return last;
    }
    synchronized void reset() {
        armed = visible = available = false;
        tools.reset();
        linkCard.reset();
        last = Surface.NONE;
        deadline = shownAt = 0;
    }
}

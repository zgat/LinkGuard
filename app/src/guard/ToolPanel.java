// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

/** ColorOS tool windows. All transitions run under the ShadeState lock. */
final class ToolPanel {
    static final String SIDEBAR = "com.coloros.smartsidebar", GAMES = "com.oplus.games";
    static final int NONE = -1, AMBIGUOUS = -2;
    // The sidebar uses a vendor window. The game assistant uses TYPE_APPLICATION_OVERLAY.
    private static final int EDGE_PANEL = 2314, APPLICATION_OVERLAY = 2038;

    /** UIDs are resolved for the current installation before registering the listener. */
    static final class Owners {
        private final int sidebar, games, trusted, excluded;
        Owners(int sidebar,int games,int trusted,int excluded) {
            this.sidebar=sidebar;
            this.games=games;
            this.trusted=trusted;
            this.excluded=excluded;
        }
        boolean matches(int display,int uid,int type,int input) {
            if (display!=0 || uid<10000 || uid>=100000 || (input & trusted)==0
                    || (input & excluded)!=0) return false;
            return (uid==sidebar && type==EDGE_PANEL) || (uid==games && type==APPLICATION_OVERLAY);
        }
    }

    // Both expanded panels cover the display. A collapsed game handle can
    // still accept touches. Compare the two axes independently of rotation.
    static boolean expanded(int width,int height,int screenWidth,int screenHeight) {
        return screenWidth>0 && screenHeight>0
                && Math.min(width,height)>=Math.max(64,Math.min(screenWidth,screenHeight)/2)
                && Math.max(width,height)>=Math.max(screenWidth,screenHeight)/2;
    }

    private int owner=NONE;
    private long opened, until;
    private boolean visible, armed;

    void update(int uid,boolean interactive,long now) {
        if (uid==AMBIGUOUS) {
            // Resolving an overlap does not prove that either panel reopened.
            visible=true;
            owner=AMBIGUOUS;
            armed=false;
        } else if (uid==NONE) {
            if (visible) until=now+ShadeState.COLLAPSE_MS;
            visible=false;
        } else if (!visible || (owner!=AMBIGUOUS && uid!=owner)) {
            visible=true;
            owner=uid;
            opened=now;
            armed=interactive;
        }
    }
    boolean consume(long now,int workUid,boolean shortcut,boolean followUp) {
        if (!armed || !shortcut || now<opened || (!visible && now>=until)) return false;
        // Attribution is a hint. Never use it alone, and never override an
        // outstanding decision on the basis of window state alone.
        if (workUid>=0 ? workUid!=owner : followUp) return false;
        armed=false;
        return true;
    }
    void cancel() { armed=false; }
    void reset() {
        visible=armed=false;
        owner=NONE;
        opened=until=0;
    }
}

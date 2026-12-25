// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.regex.Pattern;

/** ColorOS tool windows. All transitions run under the ShadeState lock. */
final class ToolPanel {
    static final String SIDEBAR = "com.coloros.smartsidebar", GAMES = "com.oplus.games";
    static final String METIS = "com.oplus.metis";
    static final long LINK_CARD_MS = 10000L;
    // WindowState.getName() prefixes the system window tag with its hex identity.
    private static final Pattern CARD = Pattern.compile("(?:[0-9a-f]{1,8} )?SeedlingCard");
    static final int NONE = -1, AMBIGUOUS = -2;
    // The sidebar uses a vendor window. The game assistant uses TYPE_APPLICATION_OVERLAY.
    private static final int EDGE_PANEL = 2314, APPLICATION_OVERLAY = 2038;

    /** UIDs are resolved for the current installation before registering the listener. */
    static final class Owners {
        private final int sidebar, games, metis, trusted, excluded;
        Owners(int sidebar,int games,int metis,int trusted,int excluded) {
            this.sidebar=sidebar;
            this.games=games;
            this.metis=metis;
            this.trusted=trusted;
            this.excluded=excluded;
        }
        boolean matches(int display,int uid,int type,int input) {
            if (display!=0 || uid<10000 || uid>=100000 || (input & trusted)==0
                    || (input & excluded)!=0) return false;
            return (uid==sidebar && type==EDGE_PANEL) || (uid==games && type==APPLICATION_OVERLAY);
        }
        // Only called for an interactive status bar sub-panel owned by System UI.
        int linkSource(int input,String name) {
            if (metis<10000 || metis>=100000 || (input & trusted)==0
                    || (input & excluded)!=0 || name==null || !CARD.matcher(name).matches()) return NONE;
            return metis;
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
    boolean consumeLink(long now,int workUid,Policy.Request r,boolean followUp) {
        // Do not infer a tap from a dismissed card or an old snapshot. With no
        // attribution, require a visible card and no competing decision.
        if (!armed || now<opened || now-opened>=LINK_CARD_MS
                || (workUid<0 && (!visible || followUp)) || r.from==null || r.to==null) return false;
        return consume(now,workUid,Replay.eligible(r) && !Replay.blankTest(r.from,r.to,r.uri),followUp);
    }
    boolean consume(long now,int workUid,boolean eligible,boolean followUp) {
        if (!armed || !eligible || now<opened || (!visible && now>=until)) return false;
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

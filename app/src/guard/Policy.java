// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Pure launch policy. Called on Binder threads. No I/O, IPC or UI here. */
public final class Policy {
    static final int PASS = 0, DENY = -1, GRANTED = -2, FROM_SHADE = -3, FROM_BANNER = -4, FROM_TOOL = -5;
    // The prompt deadline starts at interception. Only approval starts a fresh retry window.
    public static final long QUESTION_MS = 10000L;
    static final long GRANT_MS = 10000L, FALLBACK_MS = 3000L;
    static final long RETURN_MS = 120000L;
    static final String STOCK = "com.heytap.browser", EDGE = "com.microsoft.emmx",
            CHROME = "com.android.chrome";
    private static final Set<String> LOCAL = new HashSet<>(Arrays.asList(
            "file","content","android.resource","android-app-internal","data","javascript",
            "blob","tel","sms","smsto","mms","mmsto","voicemail","sip","package"));
    private static final Set<String> ESSENTIAL = new HashSet<>(Arrays.asList(
            "android","com.android.systemui","com.android.launcher","com.android.settings",
            "com.android.shell","com.android.permissioncontroller","com.google.android.permissioncontroller",
            "com.google.android.gms","com.android.phone","com.oplus.securitypermission"));
    private final Set<String> system;
    private final String home;
    private final Rules rules;
    private final ShadeState shade;
    final boolean retryEnabled, allowBanners, sameDomain;
    private int serial;
    private Request pending, grant, replay, recent, handoff;
    private ReturnPass returnPass;
    static final long DUPLICATE_MS = 1200L;
    private long recentUntil;
    private String top, refusedTarget;
    private long expires, refusedUntil;

    static boolean linkScheme(String scheme) {
        return !scheme.isEmpty() && scheme.length()<=128 && !LOCAL.contains(scheme.toLowerCase(Locale.ROOT));
    }

    static final class Request {
        final String from, to;
        final String uri, action, component, type, targetPackage, identifier;
        final Set<String> categories;
        private int id, targetUid = -1;
        Request(String from, String to, String action, String uri, String component,
                String type, Set<String> categories) {
            this(from,to,action,uri,component,type,categories,null,null);
        }
        Request(String from, String to, String action, String uri, String component,
                String type, Set<String> categories, String targetPackage, String identifier) {
            this.from = from;
            this.to = to;
            this.action = clean(action);
            this.uri = clean(uri);
            this.component = clean(component);
            this.type = clean(type);
            this.targetPackage = clean(targetPackage);
            this.identifier = clean(identifier);
            this.categories = categories == null ? Collections.emptySet() : new HashSet<>(categories);
        }
        private static String clean(String s) { return s == null ? "" : s; }
        boolean matches(Request b) {
            return uri.equals(b.uri) && sameRoute(b);
        }
        boolean sameRoute(Request b) {
            return from.equals(b.from) && to.equals(b.to)
                    && component.equals(b.component) && action.equals(b.action)
                    && type.equals(b.type) && categories.equals(b.categories)
                    && targetPackage.equals(b.targetPackage) && identifier.equals(b.identifier);
        }
        boolean isLink() {
            if (uri.isEmpty() || uri.length() > 32768) return false;
            int colon = uri.indexOf(':');
            if (colon <= 0 || colon > 128 || !linkScheme(uri.substring(0,colon))) return false;
            return opensApp() || !action.startsWith("android.")
                    || categories.contains("android.intent.category.BROWSABLE");
        }
        boolean isDirect(boolean followingBlock) {
            // Do not reinterpret a filtered URI, document, share, dial or system action
            // as a direct app launch. Android normally resolves the component for us.
            if (!uri.isEmpty() || !type.isEmpty() || categories.contains("android.intent.category.HOME")
                    || (!opensApp() && action.startsWith("android."))) return false;
            if (component.isEmpty()) return to.equals(targetPackage) || (targetPackage.isEmpty() && followingBlock);
            return component.startsWith(to+"/") && component.length()>to.length()+1;
        }
        boolean opensApp() {
            // setClassName() and setComponent() often have no action at all.
            return action.isEmpty() || action.equals("android.intent.action.MAIN")
                    || action.equals("android.intent.action.VIEW");
        }
        boolean launcherShortcut() {
            return action.equals("android.intent.action.MAIN") && categories.size()==1
                    && categories.contains("android.intent.category.LAUNCHER")
                    && uri.isEmpty() && type.isEmpty() && identifier.isEmpty()
                    && to!=null && !to.isEmpty() && (targetPackage.isEmpty() || targetPackage.equals(to))
                    && component.startsWith(to+"/") && component.length()>to.length()+1;
        }
    }

    // Keep no URL, launch identifier or callback data for the return trip.
    private static final class ReturnPass {
        final String from, to;
        final int fromUid;
        final long until;
        ReturnPass(Request approved,long now) {
            from = approved.to;
            to = approved.from;
            fromUid = approved.targetUid;
            until = now + RETURN_MS;
        }
        boolean matches(Request r,int workUid) {
            // Work attribution can veto a conflicting foreground inference.
            // It is never sufficient to authorize a launch on its own.
            return from.equals(r.from) && to.equals(r.to)
                    && (workUid < 0 || workUid == fromUid)
                    && (r.targetPackage.isEmpty() || to.equals(r.targetPackage))
                    && (r.component.isEmpty() || (r.component.startsWith(to+"/")
                            && r.component.length()>to.length()+1));
        }
    }

    Policy(Set<String> system, String home, Rules rules) {
        this(system,home,rules,new ShadeState());
    }
    Policy(Set<String> system, String home, Rules rules, ShadeState shade) {
        this(system,home,rules,shade,true,true);
    }
    Policy(Set<String> system, String home, Rules rules, ShadeState shade, boolean retryEnabled,
            boolean allowBanners) {
        this(system,home,rules,shade,retryEnabled,allowBanners,true);
    }
    Policy(Set<String> system, String home, Rules rules, ShadeState shade, boolean retryEnabled,
            boolean allowBanners, boolean sameDomain) {
        this.system = new HashSet<>(system);
        this.home = home;
        this.rules = Rules.parse(rules.encode());
        this.shade = shade;
        this.retryEnabled = retryEnabled;
        this.allowBanners = allowBanners;
        this.sameDomain = sameDomain;
    }
    private boolean excluded(String p) {
        if (p == null || p.isEmpty() || ESSENTIAL.contains(p) || p.equals(home)) return true;
        if (Rules.group(p) != 8 || p.equals(Rules.JD) || p.equals(Rules.THUNDER)) return false;
        return system.contains(p);
    }
    synchronized void foreground(String pkg) {
        if (pkg == null || !pkg.equals(top)) {
            shade.cancel();
            pending = grant = replay = recent = null;
            // Only the transition into the approved destination may keep the pass.
            if (returnPass!=null && !returnPass.from.equals(pkg)) returnPass=null;
            // The dispatcher may become foreground before forwarding the VIEW.
            if (handoff!=null && !handoff.to.equals(pkg)) handoff=null;
            refusedTarget = null;
            expires = refusedUntil = 0;
            top = pkg;
        }
    }
    synchronized String front() { return top; }

    // Called only from the service handler, outside the Android launch callback.
    synchronized void noteTargetUid(int id,int uid) {
        if (pending!=null && pending.id==id) pending.targetUid=uid;
    }
    synchronized boolean canReplay(int id, long now) {
        return waiting(id,now) && Replay.eligible(pending);
    }
    synchronized Request allowReplay(int id, String token, long now) {
        if (token==null || token.isEmpty() || !canReplay(id,now)) return null;
        approve(Replay.request(pending,token),now);
        return replay;
    }
    long approvalMs() { return retryEnabled ? GRANT_MS : Replay.DELIVERY_MS; }
    private void approve(Request outbound, long now) {
        if (pending.to.equals(refusedTarget)) refusedTarget = null;
        // Keep the original identity to suppress a racing caller even when only
        // the tagged request from the confirmation activity may proceed.
        grant = pending;
        replay = outbound;
        expires = now + approvalMs();
        pending = null;
    }
    private int consumeGrant(long now,boolean tagged) {
        // The caller may be retrying at the same time as our confirmation activity.
        // Both requests spend one grant. Suppress a second prompt during the switch.
        if (replay!=null) {
            recent = grant;
            recentUntil = now + DUPLICATE_MS;
            handoff = tagged ? replay : null;
        }
        // Both a verified replay and a retry from the original app arrive here.
        // A tap on Allow once that never launches anything must not arm a return.
        returnPass = new ReturnPass(grant,now);
        grant = replay = null;
        return GRANTED;
    }
    private boolean retryMatches(Request approved,Request incoming) {
        if (approved==null || !approved.sameRoute(incoming)) return false;
        if (approved.uri.equals(incoming.uri)) return true;
        return retryEnabled && sameDomain && Replay.VIEW.equals(incoming.action)
                && incoming.identifier.isEmpty() && incoming.type.isEmpty()
                && Replay.sameWebOrigin(approved.uri,incoming.uri);
    }

    private void refused(String target,long at) {
        // Remember only the destination for this foreground app. A late timer must
        // never extend the window, and no URL is retained after rejection.
        refusedTarget = target;
        refusedUntil = at + FALLBACK_MS;
    }
    // Positive = enqueue one question. DENY never stacks dialogs.
    int start(Request r, long now) { return start(r,now,-1); }
    synchronized int start(Request r, long now, int workUid) {
        expire(now);
        if (r == null) return PASS;
        // A delayed or altered synthetic launch must never become a new question,
        // a notification exemption, or an unrestricted launch after a task switch.
        if (r.identifier.startsWith(Replay.PREFIX)) {
            if (replay!=null && replay.matches(r)) return consumeGrant(now,true);
            if (handoff==null || top==null || !top.equals(r.from)
                    || !Replay.continuesInTarget(handoff,r)) return DENY;
            handoff=null;
            return PASS;
        }
        // An unattributed banner or tool must not override a pending decision,
        // recent refusal or one-time grant. Exempt launches also spend a pass.
        boolean followUp = pending!=null || grant!=null || recent!=null
                || (r.to!=null && r.to.equals(refusedTarget));
        ShadeState.Surface source = shade.consume(now,workUid,allowBanners,followUp,r.launcherShortcut());
        if (excluded(r.from) || excluded(r.to) || !r.from.equals(top)
                || r.from.equals(r.to)) return PASS;
        boolean retry = r.to.equals(refusedTarget);
        boolean direct = r.isDirect(retry || (pending!=null && r.to.equals(pending.to)));
        if (!direct && !r.isLink()) return PASS;
        // A system panel launch must not inherit the rules or a one-time
        // grant from the application that remains visible underneath.
        if (source!=ShadeState.Surface.NONE) {
            // A prompt for the app underneath may still be queued on the handler.
            pending = grant = replay = handoff = null;
            returnPass = null;
            expires = 0;
            if (source==ShadeState.Surface.TOOL) return FROM_TOOL;
            return source==ShadeState.Surface.PANEL ? FROM_SHADE : FROM_BANNER;
        }
        boolean onlyAppRule = direct && !r.opensApp() && pending==null && !retry
                && (grant==null || !r.to.equals(grant.to));
        int choice = rules.decide(r.from,r.to,onlyAppRule);
        if (choice == Rules.BLOCK) {
            if (!direct || !retry) refused(r.to,now);
            return DENY;
        }
        if (choice!=Rules.ALLOW && direct && retry) return DENY;
        if (returnPass!=null && returnPass.matches(r,workUid)) {
            // Let Android deliver the original callback. Never replay it or arm
            // another trip in the opposite direction.
            returnPass=null;
            return PASS;
        }
        if (choice == Rules.ALLOW) return PASS;
        if (retryMatches(grant,r)) return retryEnabled ? consumeGrant(now,false) : DENY;
        if (recent!=null && recent.matches(r)) return DENY;
        if (pending != null) return DENY;
        grant = replay = handoff = null;
        returnPass = null;
        pending = r;
        pending.targetUid = -1;
        if (++serial <= 0) serial = 1;
        expires = now + QUESTION_MS;
        return pending.id = serial;
    }
    synchronized boolean waiting(int id, long now) {
        expire(now);
        return pending != null && pending.id == id;
    }
    synchronized boolean answer(int id, boolean allow, long now) {
        if (!waiting(id, now)) return false;
        if (allow && retryEnabled) {
            approve(null,now);
            return true;
        }
        // A plain approval (including an old client without a receiver) must
        // never arm a retry when the setting is off.
        refused(pending.to,now);
        expires = 0;
        pending = null;
        return !allow;
    }
    synchronized void expire(long now) {
        if (now >= expires) {
            if (pending!=null) refused(pending.to,expires);
            grant = replay = pending = null;
            expires = 0;
        }
        if (now >= refusedUntil) refusedTarget = null;
        if (now >= recentUntil) recent = handoff = null;
        if (returnPass!=null && now>=returnPass.until) returnPass=null;
    }
}

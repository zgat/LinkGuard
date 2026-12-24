// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Pure launch policy. Called on Binder threads. No I/O, IPC or UI here. */
public final class Policy {
    static final int PASS = 0, DENY = -1, GRANTED = -2, FROM_SHADE = -3;
    static final long QUESTION_MS = 20000L, GRANT_MS = 15000L, FALLBACK_MS = 3000L;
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
    private int serial;
    private Request pending, grant;
    private String top, refusedTarget;
    private long expires, refusedUntil;

    static final class Request {
        final String from, to;
        private final String uri, action, component, type, targetPackage, identifier;
        private final Set<String> categories;
        private int id;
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
            return from.equals(b.from) && to.equals(b.to) && uri.equals(b.uri)
                    && component.equals(b.component) && action.equals(b.action)
                    && type.equals(b.type) && categories.equals(b.categories)
                    && targetPackage.equals(b.targetPackage) && identifier.equals(b.identifier);
        }
        boolean isLink() {
            if (uri.isEmpty() || uri.length() > 32768) return false;
            int colon = uri.indexOf(':');
            if (colon <= 0 || colon > 128 || LOCAL.contains(uri.substring(0,colon).toLowerCase(Locale.ROOT))) return false;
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
    }

    Policy(Set<String> system, String home, Rules rules) {
        this(system,home,rules,new ShadeState());
    }
    Policy(Set<String> system, String home, Rules rules, ShadeState shade) {
        this.system = new HashSet<>(system);
        this.home = home;
        this.rules = Rules.parse(rules.encode());
        this.shade = shade;
    }
    private boolean excluded(String p) {
        if (p == null || p.isEmpty() || ESSENTIAL.contains(p) || p.equals(home)) return true;
        if (Rules.group(p) != 8 || p.equals(Rules.JD) || p.equals(Rules.THUNDER)) return false;
        return system.contains(p);
    }
    synchronized void foreground(String pkg) {
        if (pkg == null || !pkg.equals(top)) {
            shade.cancel();
            pending = grant = null;
            refusedTarget = null;
            expires = refusedUntil = 0;
            top = pkg;
        }
    }
    synchronized String front() { return top; }

    private void refused(String target,long at) {
        // Remember only the destination for this foreground app. A late timer must
        // never extend the window, and no URL is retained after rejection.
        refusedTarget = target;
        refusedUntil = at + FALLBACK_MS;
    }
    // Positive = enqueue one question. DENY never stacks dialogs.
    synchronized int start(Request r, long now) {
        expire(now);
        if (r == null) return PASS;
        // Even a launch that needs no check (e.g. a same-app notification)
        // consumes the signal. Never carry it into the next unrelated launch.
        boolean fromShade = shade.consume(now);
        if (excluded(r.from) || excluded(r.to) || !r.from.equals(top)
                || r.from.equals(r.to)) return PASS;
        boolean retry = r.to.equals(refusedTarget);
        boolean direct = r.isDirect(retry || (pending!=null && r.to.equals(pending.to)));
        if (!direct && !r.isLink()) return PASS;
        // A notification is a user launch. It must not inherit either a rule or a
        // one-time grant from the application visible behind the shade.
        if (fromShade) {
            grant = null;
            return FROM_SHADE;
        }
        boolean onlyAppRule = direct && !r.opensApp() && pending==null && !retry
                && (grant==null || !r.to.equals(grant.to));
        int choice = rules.decide(r.from,r.to,onlyAppRule);
        if (choice == Rules.ALLOW) return PASS;
        if (choice == Rules.BLOCK) {
            if (!direct || !retry) refused(r.to,now);
            return DENY;
        }
        if (direct && retry) return DENY;
        if (grant != null && grant.matches(r)) {
            grant = null;
            return GRANTED;
        }
        if (pending != null) return DENY;
        grant = null;
        pending = r;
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
        if (!allow) refused(pending.to,now);
        else if (pending.to.equals(refusedTarget)) refusedTarget = null;
        grant = allow ? pending : null;
        expires = allow ? now + GRANT_MS : 0;
        pending = null;
        return true;
    }
    synchronized void expire(long now) {
        if (now >= expires) {
            if (pending!=null) refused(pending.to,expires);
            grant = pending = null;
            expires = 0;
        }
        if (now >= refusedUntil) refusedTarget = null;
    }
}

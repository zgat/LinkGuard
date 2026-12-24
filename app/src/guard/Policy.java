// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Pure launch policy. Called on Binder threads. No I/O, IPC or UI here. */
public final class Policy {
    static final int PASS = 0, DENY = -1, GRANTED = -2;
    static final long QUESTION_MS = 20000L, GRANT_MS = 15000L;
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
    private int serial;
    private Request pending, grant;
    private String top;
    private long expires;

    static final class Request {
        final String from, to;
        private final String uri, action, component, type;
        private final Set<String> categories;
        private int id;
        Request(String from, String to, String action, String uri, String component,
                String type, Set<String> categories) {
            this.from = from;
            this.to = to;
            this.action = clean(action);
            this.uri = clean(uri);
            this.component = clean(component);
            this.type = clean(type);
            this.categories = categories == null ? Collections.emptySet() : new HashSet<>(categories);
        }
        private static String clean(String s) { return s == null ? "" : s; }
        boolean matches(Request b) {
            return from.equals(b.from) && to.equals(b.to) && uri.equals(b.uri)
                    && component.equals(b.component) && action.equals(b.action)
                    && type.equals(b.type) && categories.equals(b.categories);
        }
        boolean isLink() {
            if (uri.isEmpty() || uri.length() > 32768) return false;
            int colon = uri.indexOf(':');
            if (colon <= 0 || colon > 128 || LOCAL.contains(uri.substring(0,colon).toLowerCase(Locale.ROOT))) return false;
            return action.equals("android.intent.action.VIEW") || action.isEmpty()
                    || !action.startsWith("android.") || categories.contains("android.intent.category.BROWSABLE");
        }
    }

    Policy(Set<String> system, String home, Rules rules) {
        this.system = new HashSet<>(system);
        this.home = home;
        this.rules = Rules.parse(rules.encode());
    }
    private boolean excluded(String p) {
        if (p == null || p.isEmpty() || ESSENTIAL.contains(p) || p.equals(home)) return true;
        if (Rules.group(p) != 8 || p.equals(Rules.JD) || p.equals(Rules.THUNDER)) return false;
        return system.contains(p);
    }
    synchronized void foreground(String pkg) {
        if (pkg == null || !pkg.equals(top)) {
            pending = grant = null;
            expires = 0;
            top = pkg;
        }
    }
    synchronized String front() { return top; }

    // Positive = enqueue one question. PASS / GRANTED allow. DENY never stacks dialogs.
    synchronized int start(Request r, long now) {
        expire(now);
        if (r == null || excluded(r.from) || excluded(r.to) || !r.from.equals(top)
                || r.from.equals(r.to) || !r.isLink()) return PASS;
        int choice = rules.decide(r.from, r.to);
        if (choice == Rules.ALLOW) return PASS;
        if (choice == Rules.BLOCK) return DENY;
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
        grant = allow ? pending : null;
        expires = allow ? now + GRANT_MS : 0;
        pending = null;
        return true;
    }
    synchronized void expire(long now) {
        if (now >= expires) {
            grant = pending = null;
            expires = 0;
        }
    }
}

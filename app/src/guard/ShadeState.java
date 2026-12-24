// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

/** A notification may launch just before or just after the panel closes. */
final class ShadeState {
    static final long COLLAPSE_MS = 350L;
    // Framework constants are resolved once in the shell service. Match the
    // owner and type, never an app-controlled title containing "shade".
    static final class Filter {
        private final int ownerUid, shadeType, excludedFlags;
        Filter(int uid,int type,int excluded) {
            ownerUid=uid;
            shadeType=type;
            excludedFlags=excluded;
        }
        boolean matches(int display,int uid,int type,int flags) {
            return display==0 && uid==ownerUid && type==shadeType && (flags & excludedFlags)==0;
        }
    }
    private boolean interactive, expanded, armed, available;
    private long deadline;

    synchronized void interactive(boolean value) {
        interactive = value;
        if (!value) armed = false;
    }
    synchronized void update(boolean visible,long now) {
        available = true;
        if (expanded == visible) return;
        expanded = visible;
        if (visible) armed = interactive;
        else deadline = now + COLLAPSE_MS;
    }
    synchronized boolean available() { return available; }
    synchronized void cancel() { armed = false; }
    synchronized boolean consume(long now) {
        if (!armed) return false;
        armed = false;
        return expanded || now < deadline;
    }
    synchronized void reset() {
        armed = expanded = available = false;
        deadline = 0;
    }
}

// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collections;
import java.util.Set;

/** The only request the regular app may construct after an explicit approval. */
public final class Replay {
    public static final String PREFIX = "local.linkguard.app.once.";
    public static final long DELIVERY_MS = 2000L;
    static final String VIEW = "android.intent.action.VIEW";
    static final String BROWSABLE = "android.intent.category.BROWSABLE";
    private static final String DEFAULT = "android.intent.category.DEFAULT";

    private Replay() {}

    // Only a retry by the original app may vary its web URL. Do not use
    // suffixes, URL decoding or network lookups to compare authorities.
    static boolean sameWebOrigin(String original, String retry) {
        if (original.isEmpty() || retry.isEmpty() || original.length()>32768 || retry.length()>32768)
            return false;
        try {
            URI a=new URI(original), b=new URI(retry);
            String scheme=a.getScheme();
            boolean https="https".equalsIgnoreCase(scheme);
            if ((!https && !"http".equalsIgnoreCase(scheme)) || !scheme.equalsIgnoreCase(b.getScheme())
                    || a.getHost()==null || !a.getHost().equalsIgnoreCase(b.getHost())
                    || a.getRawUserInfo()!=null || b.getRawUserInfo()!=null
                    || a.getRawAuthority().endsWith(":") || b.getRawAuthority().endsWith(":")) return false;
            int standard=https?443:80;
            int first=a.getPort()==-1 ? standard : a.getPort();
            int second=b.getPort()==-1 ? standard : b.getPort();
            return first>0 && first<=65535 && first==second;
        } catch (URISyntaxException invalid) { return false; }
    }

    public static boolean blankTest(String from, String to, String uri) {
        return "local.linkguard.app".equals(from) && Rules.CHROME.equals(to) && "about:blank".equals(uri);
    }

    public static boolean validLink(String from, String to, String component, String uri) {
        if (from==null || to==null || from.equals(to) || component==null
                || !component.startsWith(to+"/") || component.length()<=to.length()+1
                || uri==null || uri.isEmpty() || uri.length()>32768) return false;
        if (blankTest(from,to,uri)) return true;
        // Never parse an intent: payload, carry URI permissions, or guess an app's home page.
        try {
            URI parsed = new URI(uri);
            String scheme = parsed.getScheme();
            return scheme!=null && Policy.linkScheme(scheme) && !"intent".equalsIgnoreCase(scheme)
                    && !"android-app".equalsIgnoreCase(scheme) && !"about".equalsIgnoreCase(scheme)
                    && parsed.getHost()!=null && parsed.getRawUserInfo()==null
                    && parsed.getPort()<=65535;
        } catch (URISyntaxException malformed) { return false; }
    }

    static boolean eligible(Policy.Request r) {
        return VIEW.equals(r.action) && r.type.isEmpty() && r.identifier.isEmpty()
                && (r.targetPackage.isEmpty() || r.to.equals(r.targetPackage))
                && r.categories.stream().allMatch(c -> BROWSABLE.equals(c) || DEFAULT.equals(c))
                && validLink(r.from,r.to,r.component,r.uri);
    }

    static Policy.Request request(Policy.Request r, String token) {
        Set<String> categories = blankTest(r.from,r.to,r.uri)
                ? Collections.emptySet() : Collections.singleton(BROWSABLE);
        return new Policy.Request(r.from,r.to,VIEW,r.uri,r.component,null,categories,r.to,PREFIX+token);
    }

    // Chrome's IntentDispatcher forwards the tagged VIEW to ChromeTabbedActivity.
    // This is a continuation inside the approved destination, never a new URL.
    static boolean continuesInTarget(Policy.Request entry, Policy.Request next) {
        return entry.identifier.equals(next.identifier) && entry.to.equals(next.to)
                && (entry.from.equals(next.from) || entry.to.equals(next.from))
                && entry.uri.equals(next.uri) && entry.action.equals(next.action)
                && entry.type.equals(next.type) && entry.categories.equals(next.categories)
                && (next.targetPackage.isEmpty() || entry.to.equals(next.targetPackage))
                && !entry.component.equals(next.component)
                && next.component.startsWith(entry.to+"/") && next.component.length()>entry.to.length()+1;
    }
}

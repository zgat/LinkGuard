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
}

// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import guard.Replay;

/** Build a fresh public VIEW in the ordinary app. Never deserialize an external Intent. */
final class LinkOpener {
    private LinkOpener() {}

    static Intent resolve(PackageManager pm, String from, String pkg, Bundle link) {
        String uri=link.getString("uri"), component=link.getString("component");
        String id=link.getString("identifier");
        if (id==null || !id.startsWith(Replay.PREFIX) || !Replay.validLink(from,pkg,component,uri))
            return null;
        ComponentName expected=ComponentName.unflattenFromString(component);
        if (expected==null || !pkg.equals(expected.getPackageName())) return null;
        Intent open=new Intent(Intent.ACTION_VIEW,Uri.parse(uri)).setPackage(pkg);
        if (!Replay.blankTest(from,pkg,uri)) open.addCategory(Intent.CATEGORY_BROWSABLE);
        // An explicit component would skip filter matching. Check the implicit
        // link first, then pin the verified handler to avoid a chooser or reroute.
        for (ResolveInfo match:pm.queryIntentActivities(open,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY))) {
            ActivityInfo a=match.activityInfo;
            if (a!=null && a.exported && a.enabled && a.permission==null
                    && pkg.equals(a.packageName) && expected.getClassName().equals(a.name))
                return open.setComponent(expected).setIdentifier(id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        return null;
    }
}

// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Owned by the settings screen. No requests are made by the interception service. */
final class UpdatePanel {
    private final Main host;
    private final String installed;
    private final Button check,open;
    private final TextView status;
    private ReleaseCheck.Result result;
    private boolean checking;

    UpdatePanel(Main host,LinearLayout parent) {
        this.host=host;
        installed=installedVersion(host);
        LinearLayout heading=host.row(parent);
        host.weight(host.label(heading,host.getString(R.string.app_name),17,host.ink,true));
        host.label(heading,"v"+installed,14,host.muted,false);
        status=host.label(parent,host.getString(R.string.update_hint),14,host.muted,false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.gap(status,8);
        LinearLayout actions=host.row(parent);
        host.gap(actions,14);
        open=host.button(actions,host.getString(R.string.releases),false,v->openPage());
        host.weight(open);
        check=host.button(actions,host.getString(R.string.check_updates),true,v->checkNow());
        host.weight(check);
        LinearLayout notices=host.row(parent);
        host.gap(notices,6);
        TextView license=host.label(notices,host.getString(R.string.license_summary),12,host.muted,false);
        host.weight(license);
        host.button(notices,host.getString(R.string.license),false,v->showNotices());
    }

    private static String installedVersion(Main host) {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(),
                    PackageManager.PackageInfoFlags.of(0)).versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void checkNow() {
        if (checking) return;
        checking=true;
        result=null;
        open.setText(host.getString(R.string.releases));
        host.available(check,false);
        check.setText(host.getString(R.string.checking_release));
        status.setTextColor(host.muted);
        status.setText(host.getString(R.string.query_release));
        new Thread(()->{
            ReleaseCheck.Result reply=ReleaseCheck.fetch(installed);
            host.runOnUiThread(()->{
                if (host.isDestroyed() || host.isFinishing()) return;
                checking=false;
                result=reply;
                render();
            });
        },"linkguard-update").start();
    }

    private void render() {
        host.available(check,true);
        check.setText(host.getString(R.string.check_updates));
        boolean newer=result.state==ReleaseCheck.State.NEWER;
        open.setText(newer?host.getString(R.string.view_new):host.getString(R.string.releases));
        status.setTextColor(newer?host.accent:host.muted);
        switch (result.state) {
            case NEWER: status.setText(host.getString(R.string.new_release,result.version)); break;
            case CURRENT: status.setText(host.getString(R.string.current)); break;
            case AHEAD: status.setText(host.getString(R.string.ahead,result.version)); break;
            case NO_RELEASE: status.setText(host.getString(R.string.no_release)); break;
            case INCOMPLETE: status.setText(host.getString(R.string.missing_apk)); break;
            case RATE_LIMIT: status.setText(host.getString(R.string.rate_limit)); break;
            case TIMEOUT: status.setText(host.getString(R.string.timeout)); break;
            case INVALID: status.setText(host.getString(R.string.invalid_release)); break;
            default: status.setText(host.getString(R.string.offline));
        }
    }

    private void openPage() {
        openBrowser(result==null?ReleaseCheck.RELEASES:result.page());
    }

    private String notice(String file) throws IOException {
        try (InputStream in=host.getAssets().open(file)) {
            return new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
    }

    private void showNotices() {
        String text;
        try {
            text=host.getString(R.string.license_intro)
                    +notice("LinkGuard-LICENSE.txt")+"\n\nShevery API\n\n"+notice("Shevery-API-LICENSE.txt")
                    +"\n\nlibsu · Copyright John \"topjohnwu\" Wu\n\n"+notice("libsu-LICENSE.txt");
        } catch (IOException unavailable) {
            host.toast(host.getString(R.string.license_error));
            return;
        }
        Dialog dialog=new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=host.col();
        panel.setBackground(host.round(host.card,24));
        panel.setForceDarkAllowed(false);
        panel.setPadding(host.dp(18),host.dp(18),host.dp(18),host.dp(12));
        host.label(panel,host.getString(R.string.license),20,host.ink,true);
        ScrollView scroll=new ScrollView(host);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        host.gap(scroll,12);
        TextView body=new TextView(host);
        body.setTextColor(host.ink);
        body.setTextSize(14);
        body.setText(text);
        body.setTextIsSelectable(true);
        scroll.addView(body);
        LinearLayout footer=host.row(panel);
        host.gap(footer,10);
        host.weight(host.button(footer,host.getString(R.string.source_code),false,v->openBrowser("https://github.com/"+ReleaseCheck.REPO)));
        host.weight(host.button(footer,host.getString(R.string.close),true,v->dialog.dismiss()));
        dialog.setContentView(panel);
        Window window=dialog.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        int height=host.getWindowManager().getCurrentWindowMetrics().getBounds().height();
        window.setLayout(host.dialogWidth(500),Math.min(host.dp(600),height*4/5));
        dialog.show();
    }

    private void openBrowser(String page) {
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(page))
                    .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            host.toast(host.getString(R.string.browser_error));
        }
    }
}

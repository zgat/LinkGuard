// SPDX-License-Identifier: GPL-3.0-only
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
        host.weight(host.label(heading,"跳转管家",17,host.ink,true));
        host.label(heading,"v"+installed,14,host.muted,false);
        status=host.label(parent,"仅在手动检查时连接 GitHub，不发送规则或浏览记录。",14,host.muted,false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.gap(status,8);
        LinearLayout actions=host.row(parent);
        host.gap(actions,14);
        open=host.button(actions,"发布页面",false,v->openPage());
        host.weight(open);
        check=host.button(actions,"检查更新",true,v->checkNow());
        host.weight(check);
        LinearLayout notices=host.row(parent);
        host.gap(notices,6);
        TextView license=host.label(notices,"© 2026 zgat · GPL-3.0-only",12,host.muted,false);
        host.weight(license);
        host.button(notices,"开源许可",false,v->showNotices());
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
        open.setText("发布页面");
        host.available(check,false);
        check.setText("检查中…");
        status.setTextColor(host.muted);
        status.setText("正在查询 GitHub 最新正式版…");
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
        check.setText("检查更新");
        boolean newer=result.state==ReleaseCheck.State.NEWER;
        open.setText(newer?"查看新版":"发布页面");
        status.setTextColor(newer?host.accent:host.muted);
        switch (result.state) {
            case NEWER: status.setText("发现新版本 v"+result.version+"，可前往 GitHub 查看和下载。"); break;
            case CURRENT: status.setText("当前已是最新正式版。"); break;
            case AHEAD: status.setText("当前版本高于 GitHub 正式版 v"+result.version+"。"); break;
            case NO_RELEASE: status.setText("暂未找到正式版，请稍后重试或查看发布页面。"); break;
            case INCOMPLETE: status.setText("最新发布尚无可用安装包，请稍后再试。"); break;
            case RATE_LIMIT: status.setText("GitHub 暂时限制请求，请稍后再试。"); break;
            case TIMEOUT: status.setText("连接超时，请检查网络后重试。"); break;
            case INVALID: status.setText("无法识别版本信息，请查看发布页面。"); break;
            default: status.setText("无法连接 GitHub，请检查网络后重试。");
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
            text="LinkGuard © 2026 zgat\nGNU GPL 版本 3（仅限该版本）。本软件不提供任何担保。\n\n"
                    +notice("LinkGuard-LICENSE.txt")+"\n\nShevery API\n\n"+notice("Shevery-API-LICENSE.txt");
        } catch (IOException unavailable) {
            host.toast("暂时无法读取内置许可文件");
            return;
        }
        Dialog dialog=new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=host.col();
        panel.setBackground(host.round(host.card,24));
        panel.setForceDarkAllowed(false);
        panel.setPadding(host.dp(18),host.dp(18),host.dp(18),host.dp(12));
        host.label(panel,"开源许可",20,host.ink,true);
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
        host.weight(host.button(footer,"项目源码",false,v->openBrowser("https://github.com/"+ReleaseCheck.REPO)));
        host.weight(host.button(footer,"关闭",true,v->dialog.dismiss()));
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
            host.toast("无法打开 GitHub，请检查浏览器和跳转规则");
        }
    }
}

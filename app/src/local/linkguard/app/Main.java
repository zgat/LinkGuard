// SPDX-License-Identifier: GPL-3.0-only
package local.linkguard.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import guard.Rules;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Main extends Activity {
    LinkApp app;
    LinearLayout root, custom, ruleRows;
    SearchBox ruleSearch;
    Button master, retry;
    TextView status, detail, method;
    TextView sourceSummary,targetSummary;
    int ink,muted,accent,paper,card,soft,line,buttonText,danger;
    private final String[] groups={"系统浏览器","Microsoft Edge","Chrome","其他应用"};
    private final String[] ids={Rules.STOCK,Rules.EDGE,Rules.CHROME,null};
    final String[] actions={"","每次询问","直接拦截","始终放行"};
    private final Map<String,String> names=new HashMap<>();

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        app=(LinkApp)getApplication();
        boolean dark=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        ink=dark?0xfff1f5f4:0xff152d2a; muted=dark?0xffb6c6c2:0xff4b6560;
        accent=dark?0xff7cdecb:0xff006454; paper=dark?0xff101615:0xfff2f6f5;
        card=dark?0xff1c2524:0xffffffff; soft=dark?0xff183731:0xffdff4ee;
        line=dark?0xff334340:0xffe4eeea; buttonText=dark?0xff0b352f:0xffffffff;
        danger=dark?0xfff99b95:0xffb3261e;
        names.put(Rules.LEGACY_OTHERS,"其他应用（旧版分组）");
        names.put(Rules.JD,"京东"); names.put(Rules.THUNDER,"迅雷");
        for(int i=0;i<3;i++) names.put(ids[i],groups[i]);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(paper);
        scroll.setForceDarkAllowed(false);
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((v,insets)-> {
            Insets s=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(s.left,s.top,s.right,s.bottom);
            return insets;
        });
        setContentView(scroll);
        int bars=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        getWindow().getInsetsController().setSystemBarsAppearance(dark?0:bars,bars);
        root=col(); root.setPadding(dp(18),dp(15),dp(18),dp(32));
        scroll.addView(root);
        LinearLayout head=row(root);
        ImageView logo=new ImageView(this); logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        head.addView(logo,new LinearLayout.LayoutParams(dp(35),dp(35)));
        TextView title=label(head,"跳转管家",24,ink,true); weight(title); title.setPadding(dp(10),0,0,0);
        Button refresh=button(head,"刷新",false,v->app.connect(true)); refresh.setBackground(round(card,20));
        LinearLayout hero=block(soft,16);
        status=label(hero,"核对中",21,ink,true);
        detail=label(hero,"",14,muted,false); gap(detail,5);
        LinearLayout controls=row(hero); gap(controls,14);
        master=button(controls,"开启拦截",true,v -> {
            if("AUTH".equals(app.state) || "WAIT".equals(app.state))app.authorize();
            else app.enable(!app.desired);
        }); weight(master);
        retry=button(controls,"重新应用",false,v->app.enable(true));
        section("全局默认");
        LinearLayout settings=block(card,0);
        LinearLayout mode=row(settings);
        weight(label(mode,"跨应用链接",16,ink,true));
        method=label(mode,"",15,accent,true);
        method.setPadding(dp(8),dp(11),0,dp(11));
        mode.setOnClickListener(v -> {if(!app.busy)ModeDialog.defaults(this);});
        note("所有应用共用此设置。桌面、系统组件和应用内链接默认放行。");
        section("白名单");
        LinearLayout allow=block(card,0);
        sourceSummary=allowRow(allow,"来源白名单",AppPicker.SOURCE_ALLOW);
        divider(allow);
        targetSummary=allowRow(allow,"目标白名单",AppPicker.TARGET_ALLOW);
        note("从来源应用跳出，或打开目标应用时直接放行。指定应用规则优先。");
        section("指定应用规则");
        custom=block(card,0);
        ruleRows=col();
        ruleSearch=new SearchBox(this,"按应用名或包名筛选规则",q->renderRules());
        custom.addView(ruleSearch,new LinearLayout.LayoutParams(-1,-2));
        custom.addView(ruleRows,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout buttons=row(custom);gap(buttons,10);
        Button addRule=button(buttons,"＋ 添加规则",false,v->pick(null,AppPicker.RULE));
        addRule.setBackground(round(soft,15));
        weight(addRule);
        note("先匹配具体来源，再匹配具体目标。指定规则优先于白名单和全局默认。");
        LinearLayout info=block(card,18);
        label(info,"如何放行",16,ink,true);
        gap(label(info,"打开前先拦住。点「允许一次」后，15 秒内重新点同一链接。应用自动重试也会消耗许可。",14,muted,false),8);
        gap(label(info,"系统不提供真实调用方，按前台应用判断。分屏、后台请求和无链接的直接启动可能误判或漏过。",14,muted,false),8);
        gap(label(info,"规则仅保存在本机，不记录网址。重启后先连接 Shevery 并打开跳转管家，确认显示「正在拦截」。卸载前请先暂停。",14,muted,false),8);
        Button test=button(info,"测试 Chrome 空白页",false,v->testLink());
        gap(test,14);
        section("关于与更新");
        new UpdatePanel(this,block(card,0));
        render();
    }
    @Override public void onResume() {
        super.onResume();
        app.refresh=this::render;
        app.connect(false);
        render();
    }
    @Override public void onPause() { app.refresh=null; super.onPause(); }
    private void render() {
        if(root==null || isFinishing())return;
        String mode=app.running()?"正在拦截":app.busy?"正在连接":app.state.equals("AUTH")?"待授权"
                :app.state.equals("WAIT")?"等待 Shevery":app.state.equals("OFF")?"已暂停":"需要检查";
        status.setText(mode);
        detail.setText(app.description());
        master.setText(app.state.equals("AUTH")?"授权 Shevery":app.state.equals("WAIT")?"重新连接"
                :app.desired?"暂停拦截":"开启拦截");
        master.setEnabled(!app.busy);master.setAlpha(app.busy?.65f:1f);
        retry.setVisibility(app.desired&&!app.running()&&!app.busy&&!app.state.equals("AUTH")
                &&!app.state.equals("WAIT")?View.VISIBLE:View.GONE);
        method.setText(actions[app.rules.mode]+"  ›");
        sourceSummary.setText(app.rules.whitelist(true).size()+" 个  ›");
        targetSummary.setText(app.rules.whitelist(false).size()+" 个  ›");
        renderRules();
    }
    private TextView allowRow(LinearLayout parent,String title,int kind) {
        LinearLayout row=row(parent);
        row.setMinimumHeight(dp(54));
        weight(label(row,title,16,ink,false));
        TextView summary=label(row,"",15,accent,true);
        row.setOnClickListener(v->pick(null,kind));
        return summary;
    }
    String sourceNames(Rules.Group group) {
        return group.allSources()?AppChoices.Scope.SOURCE.label:shortNames(group.sources);
    }
    String targetNames(Rules.Group group) {
        return group.allTargets()?AppChoices.Scope.TARGET.label:shortNames(group.targets);
    }
    private String shortNames(Set<String> entries) {
        StringBuilder out=new StringBuilder();
        int count=0;
        for(String p:entries) {
            if(count==2)break;
            if(count++>0)out.append("、");
            String label=name(p);
            int chars=label.codePointCount(0,label.length());
            out.append(chars>18?label.substring(0,label.offsetByCodePoints(0,17))+"…":label);
        }
        if(entries.size()>2)out.append(" 等 ").append(entries.size()).append(" 个");
        return out.toString();
    }
    private boolean matches(Rules.Group group,String query) {
        if(query.trim().isEmpty())return true;
        StringBuilder text=new StringBuilder();
        appendSearchTerms(text,group.sources,AppChoices.Scope.SOURCE);
        appendSearchTerms(text,group.targets,AppChoices.Scope.TARGET);
        return AppChoices.matchesRule(query,text.toString());
    }
    private void appendSearchTerms(StringBuilder text,Set<String> entries,AppChoices.Scope scope) {
        for(String p:entries) {
            text.append(p).append(' ');
            if(Rules.ALL.equals(p))text.append(scope.label);
            else text.append(name(p));
            text.append(' ');
        }
    }
    private void renderRules() {
        if(ruleSearch==null || ruleRows==null)return;
        ruleRows.removeAllViews();
        boolean emptyRules=app.rules.groups().isEmpty();
        ruleSearch.setVisibility(emptyRules?View.GONE:View.VISIBLE);
        if(emptyRules && !ruleSearch.query().isEmpty()){ruleSearch.setQuery("");return;}
        String query=ruleSearch.query();
        for(Rules.Group group:app.rules.groups()) {
            if(!matches(group,query))continue;
            LinearLayout item=row(ruleRows);
            item.setMinimumHeight(dp(56));
            item.setPadding(0,dp(10),0,dp(10));
            LinearLayout names=col();
            item.addView(names,new LinearLayout.LayoutParams(0,-2,1));
            String from=sourceNames(group),to=targetNames(group);
            if(group.sources.size()==1 && group.targets.size()==1) {
                label(names,from+" → "+to,15,ink,false);
            } else {
                label(names,from,15,ink,true);
                label(names,"→ "+to,14,muted,false);
            }
            TextView choice=label(item,actions[group.action]+"  ›",14,accent,true);
            choice.setPadding(dp(8),0,0,0);
            item.setOnClickListener(v->{if(!app.busy)ModeDialog.group(this,group,group,null);});
            divider(ruleRows);
        }
        if(ruleRows.getChildCount()==0) {
            TextView empty=label(ruleRows,emptyRules?"可选择多个来源和多个要打开的应用。":"没有匹配的规则",14,muted,false);
            gap(empty,4);
        }
    }
    private boolean loading;
    void pick(Rules.Group editing,int kind) {
        if (app.busy || loading) return;
        loading = true;
        Rules before=app.rules;
        // Read the launchable catalog once per dialog, never on each keystroke.
        new Thread(() -> {
            List<AppChoices.Entry> catalog = new ArrayList<>();
            try {
                Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                PackageManager pm = getPackageManager();
                HashSet<String> seen = new HashSet<>();
                for (ResolveInfo r : pm.queryIntentActivities(q, 0)) {
                    ApplicationInfo a = r.activityInfo.applicationInfo;
                    String p = a.packageName;
                    if (!seen.add(p)) continue;
                    if ((a.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                            && Rules.group(p) == 8 && !p.equals(Rules.THUNDER) && !p.equals(Rules.JD)) continue;
                    String label = clean(a.loadLabel(pm).toString());
                    String title = label.isEmpty() ? p : label;
                    if (p.equals(Rules.THUNDER)) title = "迅雷";
                    if (p.equals(Rules.JD)) title = "京东";
                    for (int i=0; i<3; i++) if (ids[i].equals(p)) title=groups[i];
                    catalog.add(new AppChoices.Entry(p,title,label));
                }
                Collator cmp = Collator.getInstance(Locale.CHINA);
                catalog.sort((a,b) -> {
                    int diff = cmp.compare(a.name,b.name);
                    return diff != 0 ? diff : a.pkg.compareTo(b.pkg);
                });
            } catch (RuntimeException unavailable) {
                runOnUiThread(() -> { loading=false; if (!isDestroyed()) toast("未能读取应用列表，请重试"); });
                return;
            }
            runOnUiThread(() -> {
                loading = false;
                if (isDestroyed() || isFinishing() || !hasWindowFocus()) return;
                if(before!=app.rules){toast("规则状态有变化，请重新选择");return;}
                for (AppChoices.Entry e : catalog) names.put(e.pkg,e.name);
                new AppPicker(this,catalog,editing,kind).show();
            });
        }, "linkguard-app-list").start();
    }
    private String clean(String s){return s.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();}
    String name(String pkg){
        if(!names.containsKey(pkg)){
            try {names.put(pkg,clean(getPackageManager().getApplicationInfo(pkg,0).loadLabel(getPackageManager()).toString()));}
            catch(PackageManager.NameNotFoundException absent){return pkg;}
        }
        return names.get(pkg);
    }
    void available(Button b,boolean enabled) {
        b.setEnabled(enabled);
        b.setAlpha(enabled?1f:.45f);
    }
    int dialogWidth(int maxDp) {
        int width=getWindowManager().getCurrentWindowMetrics().getBounds().width();
        return Math.min(dp(maxDp),width-dp(26));
    }
    private void testLink(){
        if(!app.running() || app.busy) {toast("请先开启拦截");return;}
        try {startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("about:blank")).setPackage(Rules.CHROME));}
        catch(RuntimeException e){ toast("Chrome 不可用或已被拦截"); }
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable round(int color,int radius){
        GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(dp(radius));return shape;
    }
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(LinearLayout parent){
        LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(l,new LinearLayout.LayoutParams(-1,-2));return l;
    }
    void weight(View v){v.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));}
    void gap(View v,int top){((LinearLayout.LayoutParams)v.getLayoutParams()).topMargin=dp(top);}
    TextView label(LinearLayout parent,String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(2),1);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);parent.addView(t);return t;
    }
    private void section(String s){TextView t=label(root,s,16,ink,true);gap(t,21);t.setPadding(dp(4),0,0,dp(9));}
    private void note(String s){TextView t=label(root,s,13,muted,false);t.setPadding(dp(5),dp(8),dp(5),0);}
    private LinearLayout block(int color,int top){
        LinearLayout l=col();l.setBackground(round(color,22));l.setPadding(dp(18),dp(15),dp(18),dp(15));
        root.addView(l,new LinearLayout.LayoutParams(-1,-2));gap(l,top);return l;
    }
    private void divider(LinearLayout parent){
        View v=new View(this);v.setBackgroundColor(line);parent.addView(v,new LinearLayout.LayoutParams(-1,1));
    }
    Button button(LinearLayout parent,String s,boolean primary,View.OnClickListener tap){
        Button b=new Button(this,null,0);b.setAllCaps(false);b.setText(s);b.setTextSize(15);
        b.setGravity(Gravity.CENTER);b.setTextColor(primary?buttonText:accent);
        b.setBackgroundTintList(null);
        b.setBackground(round(primary?accent:0x00000000,17));b.setMinHeight(dp(48));
        b.setPadding(dp(12),dp(9),dp(12),dp(9));b.setOnClickListener(tap);
        parent.addView(b,new LinearLayout.LayoutParams(-2,-2));return b;
    }
}

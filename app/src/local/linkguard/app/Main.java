// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.os.LocaleList;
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
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import guard.Rules;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Main extends Activity {
    LinkApp app;
    LinearLayout root, custom, ruleRows;
    SearchBox ruleSearch;
    Button master, retry;
    TextView status, detail, method;
    private Switch rootMode, retrySetting, bannerSetting;
    private RadioButton exactRetry, domainRetry;
    private TextView accessHint;
    TextView sourceSummary,targetSummary;
    int ink,muted,accent,paper,card,soft,line,buttonText,danger;
    private String[] groups;
    private final String[] ids={Rules.STOCK,Rules.EDGE,Rules.CHROME,null};
    String[] actions;
    private final Map<String,String> names=new HashMap<>();

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        groups=new String[]{getString(R.string.browser),"Microsoft Edge","Chrome"};
        actions=new String[]{"",getString(R.string.ask),getString(R.string.block),getString(R.string.allow)};
        app=(LinkApp)getApplication();
        boolean dark=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        ink=dark?0xfff1f5f4:0xff152d2a; muted=dark?0xffb6c6c2:0xff4b6560;
        accent=dark?0xff7cdecb:0xff006454; paper=dark?0xff101615:0xfff2f6f5;
        card=dark?0xff1c2524:0xffffffff; soft=dark?0xff183731:0xffdff4ee;
        line=dark?0xff334340:0xffe4eeea; buttonText=dark?0xff0b352f:0xffffffff;
        danger=dark?0xfff99b95:0xffb3261e;
        names.put(Rules.LEGACY_OTHERS,getString(R.string.legacy));
        names.put(Rules.JD,getString(R.string.jd)); names.put(Rules.THUNDER,getString(R.string.thunder));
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
        TextView title=label(head,getString(R.string.app_name),24,ink,true); weight(title); title.setPadding(dp(10),0,0,0);
        Button refresh=button(head,getString(R.string.refresh),false,v->app.connect(true)); refresh.setBackground(round(card,20));
        LinearLayout hero=block(soft,16);
        status=label(hero,getString(R.string.checking),21,ink,true);
        detail=label(hero,"",14,muted,false); gap(detail,5);
        LinearLayout controls=row(hero); gap(controls,14);
        master=button(controls,getString(R.string.enable),true,v -> {
            if(!app.rootMode && ("AUTH".equals(app.state) || "WAIT".equals(app.state)))app.authorize();
            else app.enable(!app.desired);
        }); weight(master);
        master.setFilterTouchesWhenObscured(true);
        retry=button(controls,getString(R.string.reapply),false,v->app.enable(true));
        retry.setFilterTouchesWhenObscured(true);
        accessSetting(block(card,12));
        section(getString(R.string.global_default));
        LinearLayout settings=block(card,0);
        LinearLayout mode=row(settings);
        weight(label(mode,getString(R.string.cross_app),16,ink,true));
        method=label(mode,"",15,accent,true);
        method.setPadding(dp(8),dp(11),0,dp(11));
        mode.setOnClickListener(v -> {if(!app.busy)ModeDialog.defaults(this);});
        note(getString(R.string.default_hint));
        section(getString(R.string.allowlists));
        LinearLayout allow=block(card,0);
        sourceSummary=allowRow(allow,getString(R.string.sources_allowed),AppPicker.SOURCE_ALLOW);
        divider(allow);
        targetSummary=allowRow(allow,getString(R.string.targets_allowed),AppPicker.TARGET_ALLOW);
        note(getString(R.string.allow_hint));
        section(getString(R.string.rules));
        custom=block(card,0);
        ruleRows=col();
        ruleSearch=new SearchBox(this,getString(R.string.filter_rules),q->renderRules());
        custom.addView(ruleSearch,new LinearLayout.LayoutParams(-1,-2));
        custom.addView(ruleRows,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout buttons=row(custom);gap(buttons,10);
        Button addRule=button(buttons,getString(R.string.add_rule),false,v->pick(null,AppPicker.RULE));
        addRule.setBackground(round(soft,15));
        weight(addRule);
        note(getString(R.string.rule_priority));
        LinearLayout info=block(card,18);
        label(info,getString(R.string.how_to),16,ink,true);
        gap(label(info,getString(R.string.retry_hint),14,muted,false),8);
        gap(label(info,getString(R.string.limits),14,muted,false),8);
        gap(label(info,getString(R.string.privacy),14,muted,false),8);
        Button test=button(info,getString(R.string.test_chrome),false,v->testLink());
        gap(test,14);
        section(getString(R.string.settings));
        LinearLayout retryCard=block(card,0);
        retrySetting=settingSwitch(retryCard,R.string.retry_setting);
        retrySetting.setOnClickListener(v -> {
            app.setRetryEnabled(retrySetting.isChecked());
            retrySetting.setChecked(app.retryEnabled);
        });
        label(retryCard,getString(R.string.retry_setting_hint),14,muted,false);
        TextView scope=label(retryCard,getString(R.string.retry_scope),15,ink,true);
        gap(scope,15);
        RadioGroup choices=new RadioGroup(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setSaveEnabled(false);
        retryCard.addView(choices,new LinearLayout.LayoutParams(-1,-2));
        exactRetry=retryOption(choices,R.string.same_link,R.string.same_link_hint,false);
        domainRetry=retryOption(choices,R.string.same_domain,R.string.same_domain_hint,true);
        LinearLayout bannerCard=block(card,12);
        bannerSetting=settingSwitch(bannerCard,R.string.banner_setting);
        bannerSetting.setOnClickListener(v -> {
            app.setAllowBanners(bannerSetting.isChecked());
            bannerSetting.setChecked(app.allowBanners);
        });
        label(bannerCard,getString(R.string.banner_setting_hint),14,muted,false);
        languageSetting(block(card,12));
        section(getString(R.string.about));
        new UpdatePanel(this,block(card,0));
        render();
    }
    private RadioButton retryOption(RadioGroup parent,int title,int hint,boolean domain) {
        RadioButton option=new RadioButton(this);
        option.setId(View.generateViewId());
        option.setSaveEnabled(false);
        option.setFilterTouchesWhenObscured(true);
        option.setText(title);
        option.setTextSize(15);
        option.setTextColor(ink);
        option.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));
        option.setMinHeight(dp(46));
        parent.addView(option,new RadioGroup.LayoutParams(-1,-2));
        TextView explanation=label(parent,getString(hint),14,muted,false);
        explanation.setPaddingRelative(dp(32),0,0,dp(5));
        option.setOnClickListener(v -> app.setSameDomain(domain));
        return option;
    }
    private Switch settingSwitch(LinearLayout parent,int title) {
        Switch control=new Switch(this);
        control.setText(title);
        control.setTextSize(16);
        control.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        control.setTextColor(ink);
        control.setSwitchPadding(dp(12));
        control.setMinHeight(dp(48));
        control.setFilterTouchesWhenObscured(true);
        control.setSaveEnabled(false);
        parent.addView(control,new LinearLayout.LayoutParams(-1,-2));
        return control;
    }
    private void accessSetting(LinearLayout parent) {
        rootMode=settingSwitch(parent,R.string.root_mode);
        accessHint=label(parent,"",14,muted,false);
        rootMode.setOnClickListener(v -> {
            boolean next=rootMode.isChecked();
            rootMode.setChecked(app.rootMode);
            if (app.busy || next==app.rootMode) return;
            if (!app.desired) { app.selectRoot(next); return; }
            new AlertDialog.Builder(this).setMessage(R.string.switch_pause)
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(R.string.pause_switch,(d,w)->app.selectRoot(next)).show();
        });
    }
    private void languageSetting(LinearLayout parent) {
        LocaleManager manager=getSystemService(LocaleManager.class);
        LocaleList override=manager.getApplicationLocales();
        int selected=override.isEmpty()?0:"zh".equals(override.get(0).getLanguage())?1:2;
        String[] labels={getString(R.string.automatic),"简体中文","English"};
        String[] tags={"","zh-CN","en"};
        label(parent,getString(R.string.language),16,ink,true);
        RadioGroup options=new RadioGroup(this);
        options.setOrientation(LinearLayout.VERTICAL);
        parent.addView(options,new LinearLayout.LayoutParams(-1,-2));
        for(int i=0;i<labels.length;i++) {
            RadioButton choice=new RadioButton(this);
            choice.setId(View.generateViewId());
            choice.setText(labels[i]);
            choice.setTextSize(15);
            choice.setTextColor(ink);
            choice.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));
            choice.setMinHeight(dp(48));
            options.addView(choice,new RadioGroup.LayoutParams(-1,-2));
            if(i==selected)options.check(choice.getId());
        }
        // Android persists the override and recreates the activity after a language change.
        options.setOnCheckedChangeListener((group,id)->{
            int index=group.indexOfChild(group.findViewById(id));
            if(index>=0)
                manager.setApplicationLocales(LocaleList.forLanguageTags(tags[index]));
        });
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
        String mode=app.running()?getString(R.string.active):app.busy?getString(R.string.connecting):app.state.equals("AUTH")?getString(R.string.needs_access)
                :app.state.equals("WAIT")?getString(R.string.waiting):app.state.equals("OFF")?getString(R.string.paused):getString(R.string.attention);
        status.setText(mode);
        detail.setText(app.description());
        rootMode.setChecked(app.rootMode);
        rootMode.setEnabled(!app.busy);
        retrySetting.setChecked(app.retryEnabled);
        retrySetting.setEnabled(!app.busy);
        (app.sameDomain ? domainRetry : exactRetry).setChecked(true);
        exactRetry.setEnabled(app.retryEnabled && !app.busy);
        domainRetry.setEnabled(app.retryEnabled && !app.busy);
        exactRetry.setAlpha(app.retryEnabled ? 1f : .5f);
        domainRetry.setAlpha(app.retryEnabled ? 1f : .5f);
        bannerSetting.setChecked(app.allowBanners);
        bannerSetting.setEnabled(!app.busy);
        accessHint.setText(app.rootMode?R.string.root_hint:R.string.standard_hint);
        master.setText(app.rootMode && !app.desired?getString(R.string.root_authorize)
                :app.state.equals("AUTH")?getString(R.string.authorize):app.state.equals("WAIT")?getString(R.string.reconnect)
                :app.desired?getString(R.string.pause):getString(R.string.enable));
        master.setEnabled(!app.busy);master.setAlpha(app.busy?.65f:1f);
        retry.setVisibility(app.desired&&!app.running()&&!app.busy&&!app.state.equals("AUTH")
                &&!app.state.equals("WAIT")?View.VISIBLE:View.GONE);
        method.setText(actions[app.rules.mode]+"  ›");
        sourceSummary.setText(getString(R.string.allow_count,app.rules.whitelist(true).size()));
        targetSummary.setText(getString(R.string.allow_count,app.rules.whitelist(false).size()));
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
        return group.allSources()?getString(R.string.all_sources):shortNames(group.sources);
    }
    String targetNames(Rules.Group group) {
        return group.allTargets()?getString(R.string.all_apps):shortNames(group.targets);
    }
    private String shortNames(Set<String> entries) {
        StringBuilder out=new StringBuilder();
        int count=0;
        for(String p:entries) {
            if(count==2)break;
            if(count++>0)out.append(getString(R.string.separator));
            String label=name(p);
            int chars=label.codePointCount(0,label.length());
            out.append(chars>18?label.substring(0,label.offsetByCodePoints(0,17))+"…":label);
        }
        if(entries.size()>2)out.append(getString(R.string.total_suffix,entries.size()));
        return out.toString();
    }
    private boolean matches(Rules.Group group,String query) {
        if(query.trim().isEmpty())return true;
        StringBuilder text=new StringBuilder();
        appendSearchTerms(text,group.sources,getString(R.string.all_sources));
        appendSearchTerms(text,group.targets,getString(R.string.all_apps));
        return AppChoices.matchesRule(query,text.toString());
    }
    private void appendSearchTerms(StringBuilder text,Set<String> entries,String wildcard) {
        for(String p:entries) {
            text.append(p).append(' ');
            if(Rules.ALL.equals(p))text.append(wildcard);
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
            TextView empty=label(ruleRows,emptyRules?getString(R.string.no_rules):getString(R.string.no_match),14,muted,false);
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
                    if (p.equals(Rules.THUNDER)) title = getString(R.string.thunder);
                    if (p.equals(Rules.JD)) title = getString(R.string.jd);
                    for (int i=0; i<3; i++) if (ids[i].equals(p)) title=groups[i];
                    catalog.add(new AppChoices.Entry(p,title,label));
                }
                Collator cmp = Collator.getInstance(getResources().getConfiguration().getLocales().get(0));
                catalog.sort((a,b) -> {
                    int diff = cmp.compare(a.name,b.name);
                    return diff != 0 ? diff : a.pkg.compareTo(b.pkg);
                });
            } catch (RuntimeException unavailable) {
                runOnUiThread(() -> { loading=false; if (!isDestroyed()) toast(getString(R.string.load_error)); });
                return;
            }
            runOnUiThread(() -> {
                loading = false;
                if (isDestroyed() || isFinishing() || !hasWindowFocus()) return;
                if(before!=app.rules){toast(getString(R.string.rules_changed));return;}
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
        if(!app.running() || app.busy) {toast(getString(R.string.enable_first));return;}
        try {startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("about:blank")).setPackage(Rules.CHROME));}
        catch(RuntimeException e){ toast(getString(R.string.chrome_error)); }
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

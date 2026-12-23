// SPDX-License-Identifier: GPL-3.0-only
package local.linkguard.app;

import android.app.Dialog;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import guard.Rules;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Two independent selection steps for rules, one for either whitelist. */
final class AppPicker extends Dialog {
    static final int RULE=0, SOURCE_ALLOW=1, TARGET_ALLOW=2;
    private final Main host;
    private final int kind;
    private final Rules original;
    private final Rules.Group editing;
    private final AppChoices sources,targets;
    private AppChoices model;
    private final SearchBox search;
    private final TextView title,count,empty,stage;
    private final Button selectedOnly,next,previous,all,invert;
    private final ListView list;
    private final Rows rows=new Rows();
    private String sourceQuery="",targetQuery="";
    private boolean reviewing;

    AppPicker(Main host,List<AppChoices.Entry> catalog,Rules.Group editing,int kind) {
        super(host);
        this.host=host;
        this.kind=kind;
        this.editing=editing;
        original=host.app.rules;
        Set<String> initial=kind!=RULE?original.whitelist(kind==SOURCE_ALLOW)
                :editing==null?Collections.emptySet():editing.sources;
        sources=new AppChoices(catalog,kind==RULE?AppChoices.Scope.SOURCE:AppChoices.Scope.WHITELIST,initial);
        targets=kind==RULE?new AppChoices(catalog,AppChoices.Scope.TARGET,
                editing==null?Collections.emptySet():editing.targets):null;
        model=sources;

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(host) {
            @Override protected void onMeasure(int w,int h) {
                int limit=host.dp(620);
                if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED)
                    limit=Math.min(limit,MeasureSpec.getSize(h));
                super.onMeasure(w,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.EXACTLY));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setForceDarkAllowed(false);
        panel.setBackground(host.round(host.card,24));
        panel.setClipToOutline(true);
        panel.setPadding(host.dp(16),host.dp(16),host.dp(16),host.dp(12));
        panel.setFocusableInTouchMode(true);
        panel.requestFocus();
        LinearLayout header=host.row(panel);
        title=host.label(header,"",19,host.ink,true);
        host.weight(title);
        stage=host.label(header,"",13,host.muted,false);
        header.setPadding(host.dp(2),0,host.dp(2),host.dp(10));
        search=new SearchBox(host,"搜索应用名或包名",s->update(true));
        panel.addView(search,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout meta=host.row(panel);
        count=host.label(meta,"",13,host.muted,false);
        count.setMaxLines(2);
        host.weight(count);
        all=tool(meta,"全选",v->bulk(false));
        invert=tool(meta,"反选",v->bulk(true));
        selectedOnly=tool(meta,"查看已选",v->{
            reviewing=!reviewing;
            search.setQuery("");
            update(true);
        });
        FrameLayout content=new FrameLayout(host);
        panel.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        list=new ListView(host);
        list.setDividerHeight(0);
        list.setFastScrollEnabled(false);
        list.setAdapter(rows);
        content.addView(list,new FrameLayout.LayoutParams(-1,-1));
        empty=new TextView(host);
        empty.setTextColor(host.muted);
        empty.setGravity(Gravity.CENTER);
        empty.setTextSize(15);
        content.addView(empty,new FrameLayout.LayoutParams(-1,-1));
        list.setEmptyView(empty);
        list.setOnItemClickListener((p,v,pos,id)->{
            // An IME or a filter can replace the results between pressing and releasing.
            if(pos<0 || pos>=model.count() || !model.at(pos).pkg.equals(v.getTag()))return;
            model.toggle(model.at(pos).pkg);
            update(false);
        });
        LinearLayout footer=host.row(panel);
        host.button(footer,"取消",false,v->dismiss());
        previous=host.button(footer,"上一步",false,v->{
            targetQuery=search.query();
            step(sources,sourceQuery);
        });
        footer.addView(new View(host),new LinearLayout.LayoutParams(0,1,1));
        next=host.button(footer,kind==RULE?"下一步":"保存",true,v->advance());
        setContentView(panel);
        Window window=getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setLayout(host.dialogWidth(510),WindowManager.LayoutParams.WRAP_CONTENT);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                |WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        step(sources,"");
    }
    private Button tool(LinearLayout parent,String label,View.OnClickListener action) {
        Button b=host.button(parent,label,false,action);
        b.setPadding(host.dp(7),0,host.dp(7),0);
        b.setMinWidth(host.dp(48));
        b.setTextSize(14);
        return b;
    }
    private void closeKeyboard() {
        if(isShowing())host.getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(search.getWindowToken(),0);
        search.clearFocus();
    }
    private void step(AppChoices choices,String query) {
        closeKeyboard();
        model=choices;
        reviewing=false;
        boolean first=model==sources;
        title.setText(kind==SOURCE_ALLOW?"来源白名单":kind==TARGET_ALLOW?"目标白名单"
                :first?"选择前台应用":"选择要打开的应用");
        stage.setText(kind!=RULE?"":first?"1 / 2":"2 / 2");
        previous.setVisibility(first?View.GONE:View.VISIBLE);
        search.setQuery(query);
        update(true);
    }
    private void bulk(boolean reverse) {
        model.selectVisible(reverse);
        update(false);
    }
    private void update(boolean scrollToTop) {
        model.filter(search.query(),reviewing);
        rows.notifyDataSetChanged();
        if(scrollToTop)list.setSelection(0);
        int n=model.selectedCount();
        empty.setText(reviewing && n==0?"还没有选择应用":"没有匹配的应用");
        count.setText(model.summary());
        selectedOnly.setText(reviewing?"返回列表":"查看已选");
        host.available(selectedOnly,reviewing || n>0);
        boolean bulk=model.hasBulkOptions();
        host.available(all,bulk && !reviewing);
        host.available(invert,bulk);
        boolean allowed=kind!=RULE?!model.selection().equals(original.whitelist(kind==SOURCE_ALLOW))
                :model==sources?n>0:Rules.combinations(sources.selection(),targets.selection())>0;
        host.available(next,allowed);
    }
    private void advance() {
        if(host.app.busy || host.app.rules!=original) {
            host.toast("规则状态有变化，请返回重新确认");
            return;
        }
        closeKeyboard();
        if(kind!=RULE) {
            try {
                host.app.save(original.withWhitelist(kind==SOURCE_ALLOW,model.selection()));
                dismiss();
            } catch(IllegalArgumentException error) {
                host.toast("白名单过长或含无效应用，请减少选择");
            }
        } else if(model==sources) {
            if(sources.selectedCount()==0)return;
            sourceQuery=search.query();
            targets.excludeSingleSource(sources.selection());
            step(targets,targetQuery);
        } else {
            try {
                Rules.Group draft=new Rules.Group(sources.selection(),targets.selection(),Rules.ASK);
                ModeDialog.group(host,editing,draft,()->{
                    host.ruleSearch.setQuery("");
                    dismiss();
                });
            } catch(IllegalArgumentException invalid) {
                host.toast("请选择能相互跳转的应用");
            }
        }
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount(){return model.count();}
        @Override public AppChoices.Entry getItem(int position){return model.at(position);}
        @Override public long getItemId(int position){return position;}
        @Override public View getView(int position,View recycled,ViewGroup parent) {
            Row row=recycled instanceof Row?(Row)recycled:new Row();
            AppChoices.Entry e=getItem(position);
            row.setTag(e.pkg);
            row.name.setText(e.name);
            row.pkg.setText(Rules.ALL.equals(e.pkg)?"包含以后新装的应用，与逐项选择互斥"
                    :Rules.LEGACY_OTHERS.equals(e.pkg)?"保留原「其他应用」开关的放行范围":e.pkg);
            row.check.setChecked(model.checked(e.pkg));
            row.setBackgroundColor(row.check.isChecked()?host.soft:Color.TRANSPARENT);
            return row;
        }
    }
    private final class Row extends LinearLayout {
        final TextView name,pkg;
        final CheckBox check;
        Row() {
            super(host);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(host.dp(8),host.dp(8),host.dp(4),host.dp(8));
            setMinimumHeight(host.dp(59));
            LinearLayout text=host.col();
            addView(text,new LayoutParams(0,-2,1));
            name=host.label(text,"",16,host.ink,false);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            pkg=host.label(text,"",12,host.muted,false);
            pkg.setSingleLine(true);
            pkg.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            check=new CheckBox(host);
            check.setClickable(false);
            check.setFocusable(false);
            check.setButtonTintList(android.content.res.ColorStateList.valueOf(host.accent));
            addView(check,new LayoutParams(-2,-2));
        }
    }
}

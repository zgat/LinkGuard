// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import guard.Rules;

/** Explicit palette for all action selectors, independent of OEM alert-dialog colors. */
final class ModeDialog extends Dialog {
    private final Main host;
    private final Rules original;
    private final Rules.Group editing,draft;
    private final Runnable saved;
    private final RadioButton[] options=new RadioButton[4];
    private final LinearLayout panel;
    private final Button apply;
    private int chosen;
    private boolean deleting;

    static void defaults(Main host) {
        new ModeDialog(host,null,null,null).show();
    }
    static void group(Main host,Rules.Group editing,Rules.Group draft,Runnable saved) {
        new ModeDialog(host,editing,draft,saved).show();
    }
    private ModeDialog(Main host,Rules.Group editing,Rules.Group draft,Runnable saved) {
        super(host);
        this.host=host;
        this.editing=editing;
        this.draft=draft;
        this.saved=saved;
        original=host.app.rules;
        boolean defaults=draft==null;
        boolean adjusting=saved!=null;
        chosen=defaults?original.mode:editing==null?0:editing.action;

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(host);
        scroll.setForceDarkAllowed(false);
        scroll.setBackground(host.round(host.card,24));
        scroll.setClipToOutline(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        panel=host.col();
        panel.setPadding(host.dp(20),host.dp(20),host.dp(20),host.dp(16));
        scroll.addView(panel);
        host.label(panel,defaults?host.getString(R.string.default_mode):adjusting?host.getString(R.string.confirm_rule):host.getString(R.string.rules),20,host.ink,true);
        if(defaults) {
            TextView hint=host.label(panel,host.getString(R.string.fallback_hint),14,host.muted,false);
            hint.setPadding(0,host.dp(6),0,host.dp(10));
        } else {
            LinearLayout summary=host.col();
            summary.setBackground(host.round(host.paper,14));
            summary.setPadding(host.dp(12),host.dp(10),host.dp(12),host.dp(10));
            panel.addView(summary,new LinearLayout.LayoutParams(-1,-2));
            host.gap(summary,12);
            host.label(summary,host.getString(R.string.source_label)+host.sourceNames(draft),14,host.ink,true);
            host.gap(host.label(summary,host.getString(R.string.target_label)+host.targetNames(draft),14,host.ink,true),4);
            long existing=original.existing(draft);
            if(draft.dynamic()) {
                host.gap(host.label(summary,host.getString(R.string.dynamic_summary),13,host.muted,false),6);
                if(draft.allSources() && draft.allTargets())
                    host.label(summary,host.getString(R.string.dynamic_priority),13,host.danger,true);
                if(adjusting && existing>(editing==null?0:editing.overlap(draft)))
                    host.label(summary,host.getString(R.string.overlap),13,host.muted,false);
            } else {
                String stats=adjusting?host.getString(R.string.changes,draft.count-existing,existing)
                        :host.getString(R.string.pair_count,draft.count);
                host.gap(host.label(summary,stats,13,host.muted,false),6);
            }
            if(adjusting && editing!=null) {
                long removed=editing.count-editing.overlap(draft);
                if(removed>0) {
                    String change=editing.dynamic()?host.getString(R.string.replace_dynamic)
                            :draft.dynamic()?host.getString(R.string.replace_fixed,editing.count)
                            :host.getString(R.string.removed,removed);
                    host.label(summary,change,13,host.muted,false);
                }
            }
            if(adjusting && !draft.dynamic() && draft.count<(long)draft.sources.size()*draft.targets.size())
                host.label(summary,host.getString(R.string.skipped),13,host.muted,false);
        }

        RadioGroup group=new RadioGroup(host);
        group.setOrientation(LinearLayout.VERTICAL);
        panel.addView(group,new LinearLayout.LayoutParams(-1,-2));
        int last=defaults?Rules.BLOCK:Rules.ALLOW;
        for(int i=1;i<=last;i++) {
            RadioButton b=options[i]=new RadioButton(host,null,0);
            b.setId(View.generateViewId());
            // Style 0 also removes the platform widget’s click and keyboard defaults.
            b.setClickable(true);
            b.setFocusable(true);
            b.setText(host.actions[i]);
            b.setButtonDrawable((Drawable)null);
            b.setCompoundDrawableTintList(null);
            b.setBackgroundTintList(null);
            b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            b.setMinHeight(host.dp(52));
            b.setPadding(host.dp(14),host.dp(10),host.dp(14),host.dp(10));
            b.setTextSize(16);
            RadioGroup.LayoutParams lp=new RadioGroup.LayoutParams(-1,-2);
            lp.topMargin=host.dp(6);
            group.addView(b,lp);
        }
        if(chosen!=0)group.check(options[chosen].getId());
        if(editing!=null && !adjusting) {
            LinearLayout edit=host.row(panel);
            host.gap(edit,6);
            host.weight(host.button(edit,host.getString(R.string.edit_apps),false,v->{
                if(!current())return;
                dismiss();
                host.pick(editing,AppPicker.RULE);
            }));
            Button remove=host.button(edit,host.getString(R.string.delete_rule),false,v->confirmRemoval());
            host.weight(remove);
            remove.setTextColor(host.danger);
        }
        LinearLayout footer=host.row(panel);
        host.gap(footer,14);
        host.weight(host.button(footer,adjusting?host.getString(R.string.back_edit):host.getString(R.string.cancel),false,v->dismiss()));
        apply=host.button(footer,host.getString(R.string.save),true,v->commit());
        host.weight(apply);
        group.setOnCheckedChangeListener((parent,id)->{
            for(int i=1;i<options.length;i++)if(options[i]!=null && options[i].getId()==id)chosen=i;
            repaint();
        });
        repaint();
        setContentView(scroll);
        Window window=getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(host.dialogWidth(420),WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private Drawable indicator(boolean on) {
        int d=host.dp(20);
        GradientDrawable ring=new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(host.dp(2),on?host.accent:host.muted);
        GradientDrawable dot=new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(on?host.accent:Color.TRANSPARENT);
        LayerDrawable mark=new LayerDrawable(new Drawable[]{ring,dot});
        int inset=host.dp(5);
        mark.setLayerInset(1,inset,inset,inset,inset);
        mark.setBounds(0,0,d,d);
        return mark;
    }
    private void repaint() {
        for(int i=1;i<options.length;i++) {
            RadioButton b=options[i];
            if(b==null)continue;
            boolean selected=chosen==i;
            b.setTextColor(selected?host.accent:host.ink);
            b.setBackground(host.round(selected?host.soft:host.card,14));
            b.setCompoundDrawablesRelative(null,null,indicator(selected),null);
        }
        host.available(apply,chosen!=0);
    }
    private boolean current() {
        if(host.app.busy || host.app.rules!=original) {
            host.toast(host.getString(R.string.review_again));
            return false;
        }
        return true;
    }
    private void confirmRemoval() {
        if(!current())return;
        deleting=true;
        panel.removeAllViews();
        host.label(panel,host.getString(R.string.delete_question),20,host.ink,true);
        host.gap(host.label(panel,host.sourceNames(editing)+" → "+host.targetNames(editing),
                15,host.ink,false),12);
        String hint=editing.dynamic()?host.getString(R.string.delete_dynamic)
                :host.getString(R.string.delete_pairs,editing.count);
        host.gap(host.label(panel,hint,14,host.muted,false),6);
        LinearLayout actions=host.row(panel);
        host.gap(actions,16);
        host.weight(host.button(actions,host.getString(R.string.cancel),false,v->dismiss()));
        Button remove=host.button(actions,host.getString(R.string.delete_confirm),false,v->commit());
        host.weight(remove);
        remove.setTextColor(host.danger);
    }
    private void commit() {
        if(!current() || chosen==0)return;
        try {
            Rules next;
            if(draft==null) {
                next=original.copy();
                next.mode=chosen;
            } else {
                next=original.revise(editing,deleting?null:draft.withAction(chosen));
            }
            host.app.save(next);
            dismiss();
            if(saved!=null)saved.run();
        } catch(IllegalArgumentException error) {
            host.toast(host.getString(R.string.invalid_rule));
        }
    }
}

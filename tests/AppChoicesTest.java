// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import guard.Rules;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class AppChoicesTest {
    private static final String X=Rules.THUNDER,J=Rules.JD,T="com.taobao.taobao",E=Rules.EDGE;
    private static int checks;
    private static void ok(boolean value) {
        if(!value)throw new AssertionError("selection case "+(checks+1));
        checks++;
    }
    private static void reject(Runnable action) {
        try {action.run();throw new AssertionError("invalid selection accepted");}
        catch(IllegalArgumentException expected){ok(true);}
    }
    private static final List<AppChoices.Entry> apps=Arrays.asList(
        new AppChoices.Entry(Rules.STOCK,"系统浏览器","浏览器极速版"),
        new AppChoices.Entry(E,"Microsoft Edge","Microsoft Edge"),
        new AppChoices.Entry(J,"京东","京东"),
        new AppChoices.Entry(J,"京东（第二入口）","京东"),
        new AppChoices.Entry(T,"淘宝","淘宝"),
        new AppChoices.Entry(X,"迅雷","迅雷"),
        new AppChoices.Entry("org.same.label","京东","京东")
    );
    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        AppChoices.Entry source=new AppChoices.Entry("*","所有来源","全部来源 所有应用");
        AppChoices.Entry target=new AppChoices.Entry("*","所有应用","全部应用 所有目标 未来 新装应用");
        AppChoices english=new AppChoices(apps,new AppChoices.Entry("*","All apps","future"),"Other apps",Set.of("*"));
        english.filter("ALL APPS",true);
        ok(english.count()==1 && english.at(0).name.equals("All apps") && english.checked("*"));
        AppChoices sources=new AppChoices(apps,source,"旧版",Collections.emptySet());
        ok(sources.count()==7 && sources.at(0).pkg.equals("*"));
        sources.filter(" 全部 来源 ",false);
        ok(sources.count()==1 && sources.at(0).pkg.equals("*"));
        ok(!sources.hasBulkOptions());
        sources.filter(" 迅雷 ",false);
        ok(sources.count()==1 && sources.at(0).pkg.equals(X));
        sources.toggle(X);
        sources.filter("ＭＩＣＲＯＳＯＦＴ   eDGe",false);
        ok(sources.count()==1 && sources.at(0).pkg.equals(E));
        sources.selectVisible(false);
        ok(sources.selection().equals(Set.of(X,E)));
        sources.filter("COM.MICROSOFT.EMMX",false);
        ok(sources.count()==1 && sources.at(0).pkg.equals(E));
        sources.filter("极速",false);
        ok(sources.count()==1 && sources.at(0).pkg.equals(Rules.STOCK));
        sources.filter("  ",false);ok(sources.count()==7);
        sources.toggle("*");ok(sources.selection().equals(Set.of("*")));
        sources.toggle(X);ok(sources.selection().equals(Set.of(X)));
        sources.toggle("*");sources.selectVisible(false);
        ok(sources.selectedCount()==6 && !sources.checked("*"));
        sources.selectVisible(true);ok(sources.selectedCount()==0);
        sources.toggle(E);sources.toggle(X);
        sources.filter("none",false);
        sources.selectVisible(true);ok(sources.selection().equals(Set.of(X,E)));
        sources.filter("",true);ok(sources.count()==2);
        reject(()->sources.toggle("not.installed"));

        AppChoices targets=new AppChoices(apps,target,"旧版",Collections.emptySet());
        targets.excludeSingleSource(Set.of(X));targets.filter("",false);
        ok(targets.count()==6 && targets.hasBulkOptions());
        targets.filter("迅雷",false);ok(targets.count()==0);
        targets.filter("所有来源",false);ok(targets.count()==0);
        reject(()->targets.toggle(X));
        targets.filter("所有应用",false);
        ok(targets.count()==1 && targets.at(0).pkg.equals("*") && !targets.hasBulkOptions());
        targets.selectVisible(false);ok(targets.selectedCount()==0);
        targets.toggle("*");ok(targets.checked("*"));
        targets.filter("",true);
        ok(targets.count()==1 && targets.at(0).name.equals("所有应用"));
        targets.excludeSingleSource(Set.of("*"));
        targets.filter("新装",false);
        ok(targets.count()==1 && targets.checked("*"));
        targets.toggle(J);ok(targets.selection().equals(Set.of(J)));
        targets.toggle("*");ok(targets.selection().equals(Set.of("*")));
        targets.filter("jingdong",false);targets.selectVisible(false);
        ok(targets.selection().equals(Set.of(J)) && targets.selectedCount()==1);
        targets.toggle(J);
        AppChoices reopened=new AppChoices(apps,target,"旧版",Set.of("*"));
        reopened.excludeSingleSource(Set.of(X));
        reopened.filter("",false);
        ok(reopened.checked("*") && reopened.count()==6);
        reopened.selectVisible(true);
        ok(!reopened.checked("*") && !reopened.checked(X) && reopened.selectedCount()==5);
        reject(()->new AppChoices(apps,target,"旧版",Set.of("*",T)));
        targets.excludeSingleSource(sources.selection());
        targets.filter("京东",false);ok(targets.count()==2);
        targets.filter("jingdong",false);
        ok(targets.count()==1 && targets.at(0).pkg.equals(J));
        targets.toggle(targets.at(0).pkg);
        targets.filter("淘宝",false);
        ok(!targets.checked(targets.at(0).pkg));
        targets.toggle(targets.at(0).pkg);
        targets.filter("none",false);
        ok(targets.count()==0 && targets.selectedCount()==2);
        targets.selectVisible(true);
        ok(targets.selection().equals(Set.of(J,T)));
        targets.filter("",false);
        ok(targets.checked(J) && targets.checked(T) && !targets.checked("org.same.label"));
        targets.filter("",true);
        ok(targets.count()==2 && targets.selection().equals(Set.of(J,T)));
        targets.toggle(J);targets.filter("",true);
        ok(targets.count()==1 && targets.at(0).pkg.equals(T));
        targets.toggle(J);targets.filter("jingdong",true);
        ok(targets.count()==1 && targets.selectedCount()==2);
        targets.filter("京东",false);
        targets.selectVisible(true);
        ok(targets.selection().equals(Set.of("org.same.label",T)));
        targets.selectVisible(false);targets.selectVisible(false);
        ok(targets.selection().equals(Set.of("org.same.label",J,T)));
        targets.toggle("org.same.label");
        targets.filter("",true);
        ok(targets.selection().equals(Set.of(J,T)));
        ok(sources.selection().equals(Set.of(X,E)));
        Set<String> external=targets.selection(); external.clear();
        ok(targets.selectedCount()==2);

        Rules initial=Rules.parse("8,1");
        initial.put(X,J,Rules.ALLOW);initial.put("*",T,Rules.ASK);
        String raw=initial.encode();
        for(int action=1;action<=3;action++){
            Rules.Group draft=new Rules.Group(sources.selection(),targets.selection(),action);
            ok(draft.count==4 && initial.existing(draft)==1);
            Rules saved=initial.revise(null,draft);
            ok(saved.groups().size()==2 && saved.mode==Rules.ASK);
            ok(saved.whitelist(true).equals(Set.of(Rules.CHROME,E,Rules.STOCK)));
            ok(saved.decide(X,J)==action && saved.decide(X,T)==action);
            ok(saved.decide(E,J)==action && saved.decide(E,T)==action);
            ok(saved.decide(Rules.STOCK,T)==Rules.ASK);
            ok(Rules.parse(saved.encode()).encode().equals(saved.encode()));
            ok(initial.encode().equals(raw));
        }
        reject(()->new Rules.Group(sources.selection(),targets.selection(),4));
        ok(initial.encode().equals(raw));
        sources.toggle("*");
        ok(sources.checked("*"));
        Rules wildcard=new Rules().revise(null,new Rules.Group(sources.selection(),targets.selection(),Rules.BLOCK));
        ok(wildcard.decide(X,T)==Rules.BLOCK && wildcard.decide(E,J)==Rules.BLOCK);
        ok(wildcard.decide("com.future.app",T)==Rules.BLOCK);
        targets.filter("",false);
        targets.selectVisible(false);
        ok(targets.selectedCount()==6 && !targets.checked("*"));
        targets.selectVisible(true);ok(targets.selectedCount()==0);
        targets.toggle("*");
        targets.excludeSingleSource(sources.selection());
        Rules.Group both=new Rules.Group(sources.selection(),targets.selection(),Rules.BLOCK);
        ok(both.allSources() && both.allTargets() && both.count==1);
        ok(new Rules().revise(null,both).decide("org.new.from","org.new.to")==Rules.BLOCK);
        ok(!AppChoices.matchesRule("迅雷 JD",X+" 迅雷 "+J+" 京东"));
        ok(AppChoices.matchesRule("xunlei 京东",X+" 迅雷 "+J+" 京东"));
        ok(AppChoices.matchesRule("JINGDONG",X+" 迅雷 "+J+" 京东"));
        ok(!AppChoices.matchesRule("Microsoft",X+" 迅雷 "+J+" 京东"));
        ok(AppChoices.matchesRule("所有来源","* 所有来源 "+T+" 淘宝"));

        AppChoices allow=new AppChoices(apps,null,"旧版",Set.of(Rules.LEGACY_OTHERS,"org.uninstalled.app",X));
        allow.filter("",true);
        ok(allow.count()==3 && allow.checked("org.uninstalled.app"));
        allow.filter("xunlei",false);allow.selectVisible(true);
        ok(allow.selection().equals(Set.of(Rules.LEGACY_OTHERS,"org.uninstalled.app")));
        allow.toggle(Rules.LEGACY_OTHERS);
        ok(allow.selectedCount()==1);
        allow.filter("",false);
        allow.selectVisible(false);
        ok(!allow.checked("*") && !allow.checked(Rules.LEGACY_OTHERS));
        reject(()->new AppChoices(apps,null,"旧版",Set.of("*")));
        reject(()->new AppChoices(apps,source,"旧版",Set.of("*",X)));

        List<AppChoices.Entry> large=new java.util.ArrayList<>();
        for(int i=0;i<700;i++)large.add(new AppChoices.Entry("org.demo.game"+i,"游戏 "+i,""));
        AppChoices left=new AppChoices(large,source,"旧版",Set.of());
        AppChoices right=new AppChoices(large,target,"旧版",Set.of());
        left.selectVisible(false);right.selectVisible(false);
        Rules.Group big=new Rules.Group(left.selection(),right.selection(),Rules.BLOCK);
        ok(big.count==700L*699);
        Rules compact=new Rules().revise(null,big);
        ok(compact.groups().size()==1 && compact.encode().length()<26000);
        Rules recovered=Rules.parse(compact.encode());
        ok(recovered.decide("org.demo.game699","org.demo.game0")==Rules.BLOCK);
        ok(recovered.decide("org.demo.game699","org.demo.game699")==Rules.ALLOW);
        right.excludeSingleSource(Set.of("org.demo.game1"));
        ok(right.selectedCount()==699);
        System.out.println("PASS "+checks+" search, bulk and whitelist checks; 489300 combinations in one group");
    }
}

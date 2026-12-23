// SPDX-License-Identifier: GPL-3.0-only
package local.linkguard.app;

import guard.Rules;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Independent per-step selection; filtering never changes saved check marks. */
final class AppChoices {
    static final class Entry {
        final String pkg, name, index;

        Entry(String pkg, String name, String installedLabel) {
            this.pkg=pkg;
            this.name=name;
            index=normalize(name+" "+pkg+" "+installedLabel);
        }
    }
    static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT);
    }
    private static boolean matches(String index,String[] words) {
        for(String word:words)if(!index.contains(word))return false;
        return true;
    }
    static boolean matchesRule(String query,String text) {
        return matches(normalize(text),normalize(query).split("\\s+"));
    }

    private final LinkedHashMap<String,Entry> options=new LinkedHashMap<>();
    private final LinkedHashSet<String> selected=new LinkedHashSet<>();
    private final List<Entry> visible=new ArrayList<>();
    private String exclude;
    AppChoices(Collection<Entry> catalog,boolean allSources,Collection<String> initial) {
        if(allSources)options.put("*",new Entry("*","所有来源","所有应用 全部来源"));
        if(initial.contains(Rules.LEGACY_OTHERS))
            options.put(Rules.LEGACY_OTHERS,new Entry(Rules.LEGACY_OTHERS,"其他应用（旧版分组）","旧版"));
        for(Entry e:catalog)if(!special(e.pkg))options.putIfAbsent(e.pkg,e);
        for(String pkg:initial) {
            // Keep already saved apps even when they no longer have a launchable activity.
            if(!options.containsKey(pkg)) {
                if(special(pkg))throw new IllegalArgumentException("invalid selection");
                options.put(pkg,new Entry(pkg,pkg,"无启动入口"));
            }
            selected.add(pkg);
        }
        if(selected.contains("*") && selected.size()!=1)throw new IllegalArgumentException("wildcard");
        filter("",false);
    }
    static boolean special(String pkg){return "*".equals(pkg) || Rules.LEGACY_OTHERS.equals(pkg);}
    void excludeSingleSource(Set<String> sources) {
        exclude=sources.size()==1?sources.iterator().next():null;
        if(exclude!=null)selected.remove(exclude);
    }
    void filter(String query,boolean selectedOnly) {
        String[] words=normalize(query).split("\\s+");
        visible.clear();
        for(Entry e:options.values()) {
            if(!e.pkg.equals(exclude) && (!selectedOnly || selected.contains(e.pkg)) && matches(e.index,words))
                visible.add(e);
        }
    }
    int count(){return visible.size();}
    Entry at(int position){return visible.get(position);}
    boolean checked(String pkg){return selected.contains(pkg);}
    int selectedCount(){return selected.size();}
    Set<String> selection(){return new LinkedHashSet<>(selected);}
    boolean hasBulkOptions() {
        for(Entry e:visible)if(!special(e.pkg))return true;
        return false;
    }
    void toggle(String pkg) {
        if(!options.containsKey(pkg) || pkg.equals(exclude))throw new IllegalArgumentException("invalid selection");
        if(selected.remove(pkg))return;
        if("*".equals(pkg))selected.clear();
        else selected.remove("*");
        selected.add(pkg);
    }
    /** Bulk actions never select a dynamic wildcard or a hidden result. */
    void selectVisible(boolean invert) {
        for(Entry e:visible) {
            if(special(e.pkg) || e.pkg.equals(exclude))continue;
            if(invert || !checked(e.pkg))toggle(e.pkg);
        }
    }
}

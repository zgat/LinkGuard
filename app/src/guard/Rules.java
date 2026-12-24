// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Validated configuration shared by the UI and the Shevery user service. */
public final class Rules {
    public static final int ASK=1, BLOCK=2, ALLOW=3;
    public static final String STOCK="com.heytap.browser", EDGE="com.microsoft.emmx",
            CHROME="com.android.chrome", THUNDER="com.xunlei.downloadprovider", JD="com.jingdong.app.mall";
    // The old "other apps" switch applied to future installations, too.
    public static final String LEGACY_OTHERS="@others";
    public static final String ALL="*";
    public static final int LIMIT=256;
    private static final int MAX_CHARS=163840;
    private static final Pattern PACKAGE=Pattern.compile("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+");
    public int mode=ASK;
    private Set<String> sourceAllow=Collections.emptySet(), targetAllow=Collections.emptySet();
    private final ArrayList<Group> entries=new ArrayList<>();

    public static int group(String p) {
        if (STOCK.equals(p)) return 1;
        if (EDGE.equals(p)) return 2;
        if (CHROME.equals(p)) return 4;
        return 8;
    }
    private static Set<String> checked(Collection<String> values,boolean wildcard,boolean others) {
        LinkedHashSet<String> result=new LinkedHashSet<>();
        for(String p:values) {
            if (!(wildcard && ALL.equals(p) && values.size()==1)
                    && !(others && LEGACY_OTHERS.equals(p))
                    && (p==null || p.length()>255 || !PACKAGE.matcher(p).matches()))
                throw new IllegalArgumentException("invalid package");
            if (!result.add(p)) throw new IllegalArgumentException("duplicate package");
        }
        return Collections.unmodifiableSet(result);
    }
    /** Count stored patterns. ALL on both sides is one pattern, never a self-launch. */
    public static long combinations(Set<String> from,Set<String> to) {
        long count=(long) from.size()*to.size();
        Set<String> small=from.size()<=to.size()?from:to;
        Set<String> large=small==from?to:from;
        for(String p:small) if(!ALL.equals(p) && large.contains(p)) count--;
        return count;
    }
    private static Set<String> intersection(Set<String> a,Set<String> b) {
        Set<String> result=new LinkedHashSet<>(a);
        result.retainAll(b);
        return result;
    }
    private static Set<String> without(Set<String> a,Set<String> b) {
        Set<String> result=new LinkedHashSet<>(a);
        result.removeAll(b);
        return result;
    }
    /** A group covers its Cartesian product except launches within one app. */
    public static final class Group {
        public final Set<String> sources,targets;
        public final int action;
        public final long count;
        public Group(Collection<String> from,Collection<String> to,int action) {
            sources=checked(from,true,false);
            targets=checked(to,true,false);
            count=combinations(sources,targets);
            if(count<=0 || action<ASK || action>ALLOW) throw new IllegalArgumentException("empty or invalid group");
            this.action=action;
        }
        public boolean allSources(){return sources.contains(ALL);}
        public boolean allTargets(){return targets.contains(ALL);}
        public boolean dynamic(){return allSources() || allTargets();}
        public boolean contains(String from,String to) {
            return (ALL.equals(from) || !from.equals(to)) && sources.contains(from) && targets.contains(to);
        }
        // Compare stored patterns literally so editing a wildcard never removes specific exceptions.
        public long overlap(Group other) {
            if(Collections.disjoint(sources,other.sources) || Collections.disjoint(targets,other.targets)) return 0;
            return combinations(intersection(sources,other.sources),intersection(targets,other.targets));
        }
        public Group withAction(int value){return new Group(sources,targets,value);}
        private String encode(){return String.join("+",sources)+">"+String.join("+",targets)+","+action;}
    }

    public List<Group> groups(){return Collections.unmodifiableList(entries);}
    public Set<String> whitelist(boolean source){return source?sourceAllow:targetAllow;}
    public Rules copy() {
        Rules next=new Rules();
        next.mode=mode;
        next.sourceAllow=sourceAllow;
        next.targetAllow=targetAllow;
        next.entries.addAll(entries);
        return next;
    }
    public Rules withWhitelist(boolean source,Collection<String> allowed) {
        Rules next=copy();
        if(source) next.sourceAllow=checked(allowed,false,true);
        else next.targetAllow=checked(allowed,false,false);
        next.encode();
        return next;
    }
    public boolean whitelisted(String from,String to) {
        return sourceAllow.contains(from) || targetAllow.contains(to) ||
                (sourceAllow.contains(LEGACY_OTHERS) && group(from)==8);
    }
    public int decide(String from,String to) {
        return decide(from,to,false);
    }
    // Custom actions outside a redirect may be login or SDK hand-offs.
    // Only extend an explicit app rule to those, never the global default.
    int decide(String from,String to,boolean requireAppRule) {
        if(from==null || to==null || from.equals(to))return ALLOW;
        // Specific source wins first, then specific target. Insertion order never breaks a tie.
        int sourceRule=0,targetRule=0,anyRule=0;
        for(int i=0;i<entries.size();i++) {
            Group g=entries.get(i);
            if(g.sources.contains(from)) {
                if(g.targets.contains(to))return g.action;
                if(g.allTargets())sourceRule=g.action;
            } else if(g.allSources()) {
                if(g.targets.contains(to))targetRule=g.action;
                else if(g.allTargets())anyRule=g.action;
            }
        }
        if(sourceRule!=0)return sourceRule;
        if(targetRule!=0)return targetRule;
        if(anyRule!=0)return anyRule;
        return requireAppRule || whitelisted(from,to)?ALLOW:mode;
    }
    public long existing(Group incoming) {
        long n=0;
        for(Group item:entries)n+=item.overlap(incoming);
        return n;
    }
    public Group exact(String from,String to) {
        for(Group item:entries)if(item.contains(from,to))return item;
        return null;
    }
    private void append(Set<String> from,Set<String> to,int action) {
        if(combinations(from,to)>0)entries.add(new Group(from,to,action));
    }
    /** Replace only the overlapping pairs. Old values never reappear after deleting a newer group. */
    public Rules revise(Group editing,Group incoming) {
        if(editing!=null && !entries.contains(editing))throw new IllegalArgumentException("stale group");
        if(editing==null && incoming==null)throw new IllegalArgumentException("nothing to change");
        Rules next=copy();
        next.entries.clear();
        if(editing==null) next.entries.add(incoming);
        for(Group old:entries) {
            if(old==editing) {
                if(incoming!=null)next.entries.add(incoming);
            } else if(incoming==null || old.overlap(incoming)==0) {
                next.entries.add(old);
            } else {
                next.append(without(old.sources,incoming.sources),old.targets,old.action);
                next.append(intersection(old.sources,incoming.sources),without(old.targets,incoming.targets),old.action);
            }
        }
        next.encode();
        return next;
    }
    public void put(String from,String to,int action) {
        Group add=new Group(Collections.singleton(from),Collections.singleton(to),action);
        Rules next=revise(null,add);
        entries.clear();
        entries.addAll(next.entries);
    }
    public String encode() {
        if(mode!=ASK && mode!=BLOCK)throw new IllegalArgumentException("invalid mode");
        if(entries.size()>LIMIT)throw new IllegalArgumentException("group limit");
        StringBuilder out=new StringBuilder("G,"+mode);
        if(!sourceAllow.isEmpty())out.append("\nF,").append(String.join("+",sourceAllow));
        if(!targetAllow.isEmpty())out.append("\nT,").append(String.join("+",targetAllow));
        for(Group g:entries)out.append('\n').append(g.encode());
        if(out.length()>MAX_CHARS)throw new IllegalArgumentException("configuration size");
        return out.toString();
    }
    private static List<String> split(String raw){return Arrays.asList(raw.split("\\+",-1));}
    public static Rules parse(String raw) {
        if(raw==null || raw.length()>MAX_CHARS)throw new IllegalArgumentException("size");
        String[] lines=raw.split("\n",-1);
        boolean legacy=lines[0].matches("([0-9]|1[0-5]),[12]");
        if(lines.length>LIMIT+3 || (!legacy && !lines[0].matches("G,[12]")))
            throw new IllegalArgumentException("header");
        Rules r=new Rules();
        r.mode=lines[0].charAt(lines[0].length()-1)-'0';
        if(legacy) {
            int mask=Integer.parseInt(lines[0].split(",")[0]);
            LinkedHashSet<String> disabled=new LinkedHashSet<>();
            for(String p:new String[]{STOCK,EDGE,CHROME,LEGACY_OTHERS})
                if((mask&group(p))==0)disabled.add(p);
            r.sourceAllow=Collections.unmodifiableSet(disabled);
        }
        for(int i=1;i<lines.length;i++) {
            String line=lines[i];
            if(!legacy && (line.startsWith("F,") || line.startsWith("T,"))) {
                if(line.startsWith("F,"))r.sourceAllow=checked(split(line.substring(2)),false,true);
                else r.targetAllow=checked(split(line.substring(2)),false,false);
                continue;
            }
            String[] parts=line.split("[>,]",-1);
            if(parts.length!=3 || !parts[2].matches("[123]") || (legacy && (line.contains("+") || ALL.equals(parts[1]))))
                throw new IllegalArgumentException("invalid rule");
            Group group=new Group(split(parts[0]),split(parts[1]),Integer.parseInt(parts[2]));
            if(r.existing(group)>0)throw new IllegalArgumentException("overlapping rules");
            r.entries.add(group);
        }
        String canonical=r.encode();
        if(!legacy && !canonical.equals(raw))throw new IllegalArgumentException("noncanonical");
        return r;
    }
}

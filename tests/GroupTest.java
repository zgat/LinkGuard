// SPDX-License-Identifier: GPL-3.0-only
package guard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class GroupTest {
    private static final String X=Rules.THUNDER,J=Rules.JD,E=Rules.EDGE,
            C=Rules.CHROME,B=Rules.STOCK,T="com.taobao.taobao";
    private static final List<String> apps=Arrays.asList(X,J,E,C,B,T,"com.other.game","net.foo.bar");
    private static int checks;
    private static void ok(boolean condition) {
        if(!condition)throw new AssertionError("group assertion "+(checks+1));
        checks++;
    }
    private static void reject(Runnable action) {
        try {action.run();throw new AssertionError("expected error");}
        catch(IllegalArgumentException expected){ok(true);}
    }
    private static void migration() {
        for(int mask=0;mask<16;mask++)for(int mode=1;mode<=2;mode++) {
            String old=mask+","+mode+"\n*>"+J+",2\n"+X+">"+J+",3\n"+C+">"+T+",1";
            Rules r=Rules.parse(old);
            Rules persisted=Rules.parse(r.encode());
            for(String from:apps)for(String to:apps) {
                int expected=from.equals(to)?Rules.ALLOW:to.equals(J)?(from.equals(X)?Rules.ALLOW:Rules.BLOCK)
                        :from.equals(C)&&to.equals(T)?Rules.ASK:(mask&Rules.group(from))==0?Rules.ALLOW:mode;
                ok(r.decide(from,to)==expected && persisted.decide(from,to)==expected);
            }
            ok(r.decide("net.later.installed",T)==((mask&8)==0?Rules.ALLOW:mode));
        }
        Rules phone=Rules.parse("8,1");
        ok(phone.whitelist(true).equals(Set.of(C,E,B)) && phone.whitelist(false).isEmpty());
        ok(phone.groups().isEmpty());
        ok(phone.decide(X,J)==Rules.ASK && phone.decide(E,J)==Rules.ALLOW);
        ok(phone.withWhitelist(true,Set.of()).decide(E,J)==Rules.ASK);
    }
    private static void precedence() {
        Rules r=new Rules().withWhitelist(true,Set.of(X)).withWhitelist(false,Set.of(T));
        r.mode=Rules.BLOCK;
        ok(r.decide(X,J)==Rules.ALLOW && r.decide(E,T)==Rules.ALLOW);
        ok(r.decide(J,X)==Rules.BLOCK && r.decide(T,E)==Rules.BLOCK);
        r.put("*",T,Rules.BLOCK);
        r.put(X,T,Rules.ASK);
        ok(r.decide(X,T)==Rules.ASK && r.decide(E,T)==Rules.BLOCK);
        r.put("*",T,Rules.ALLOW);
        ok(r.decide(X,T)==Rules.ASK && r.decide(E,T)==Rules.ALLOW);
        String raw=r.encode();
        Rules.Group group=new Rules.Group(Set.of(X,E),Set.of(J,T),Rules.BLOCK);
        Rules override=r.revise(null,group);
        ok(override.decide(X,T)==Rules.BLOCK && override.decide(E,J)==Rules.BLOCK);
        ok(r.encode().equals(raw));
        Rules edit=override.revise(group,new Rules.Group(Set.of(X),Set.of(J),Rules.ASK));
        ok(edit.decide(X,J)==Rules.ASK && edit.decide(E,T)==Rules.ALLOW);
        ok(edit.decide(X,T)==Rules.ALLOW);
        reject(()->edit.revise(group,null));
        Rules subset=override.revise(null,new Rules.Group(Set.of(X),Set.of(J),Rules.ALLOW));
        ok(subset.decide(X,J)==Rules.ALLOW);
        ok(subset.decide(X,T)==Rules.BLOCK && subset.decide(E,J)==Rules.BLOCK && subset.decide(E,T)==Rules.BLOCK);
        Rules deleted=subset.revise(subset.exact(X,J),null);
        ok(deleted.exact(X,J)==null && deleted.decide(X,J)==Rules.ALLOW);
        ok(deleted.decide(X,T)==Rules.BLOCK && deleted.decide(E,J)==Rules.BLOCK);
        Rules.Group mixed=new Rules.Group(Set.of(X,E),Set.of(E,C),Rules.ASK);
        ok(mixed.count==3 && !mixed.contains(E,E));
        ok(mixed.overlap(new Rules.Group(Set.of(E),Set.of(X),Rules.ASK))==0);
        ok(Rules.parse(override.encode()).encode().equals(override.encode()));
        Policy p=new Policy(Collections.singleton("org.system.tools"),"org.home.launcher",override);
        p.foreground(X);
        ok(p.start(PolicyTest.link(X,T,"scheme://test"),1)==Policy.DENY);
        ok(p.start(PolicyTest.link(X,X,"scheme://test"),1)==Policy.PASS);
        ok(p.start(PolicyTest.link(X,"org.system.tools","scheme://test"),1)==Policy.PASS);
    }
    private static Set<String> subset(Random rng) {
        Set<String> result=new LinkedHashSet<>();
        for(String name:apps)if(rng.nextBoolean())result.add(name);
        if(result.isEmpty())result.add(apps.get(rng.nextInt(apps.size())));
        return result;
    }
    private static void write(Map<String,Integer> model,Rules.Group g,boolean delete) {
        for(String f:g.sources)for(String t:g.targets)if(!f.equals(t)) {
            if(delete)model.remove(f+">"+t);
            else model.put(f+">"+t,g.action);
        }
    }
    private static void differential() {
        Random rng=new Random(20261223L);
        Rules r=new Rules().withWhitelist(true,Set.of(C,X)).withWhitelist(false,Set.of(J));
        Map<String,Integer> model=new HashMap<>();
        for(int step=0;step<1000;step++) {
            String before=r.encode();
            Rules.Group editing=r.groups().isEmpty() || rng.nextInt(3)==0?null:
                    r.groups().get(rng.nextInt(r.groups().size()));
            if(editing!=null)write(model,editing,true);
            Rules.Group draft=null;
            if(editing==null || rng.nextInt(4)>0) {
                Set<String> from=rng.nextInt(5)==0?Set.of("*"):subset(rng);
                Set<String> to=subset(rng);
                if(Rules.combinations(from,to)==0)to.addAll(apps);
                draft=new Rules.Group(from,to,1+rng.nextInt(3));
                write(model,draft,false);
            }
            Rules next=r.revise(editing,draft);
            ok(r.encode().equals(before));
            r=Rules.parse(next.encode());
            long sum=0;
            for(Rules.Group group:r.groups())sum+=group.count;
            ok(sum==model.size());
            for(String f:apps)for(String t:apps) {
                int expected=f.equals(t)?Rules.ALLOW:model.getOrDefault(f+">"+t,model.getOrDefault("*>"+t,
                        f.equals(C)||f.equals(X)||t.equals(J)?Rules.ALLOW:Rules.ASK));
                ok(r.decide(f,t)==expected);
            }
        }
    }
    private static void limits() {
        for(String bad:new String[]{"G,3","G,1\nF,","G,1\nF,*","G,1\nT,@others","G,1\nT,a.b\nT,a.b",
                "G,1\nF,a.b+a.b","G,1\nF,a.b\nF,b.c","G,1\nF,a.b\nF,ab!","G,1\n*>*,2",
                "G,1\n*+org.a>x.y,1","G,1\nx.a+x.a>x.b,1","G,1\nx.a>x.b+x.b,1","G,1\nx.a>x.a,2",
                "G,1\nx.a+x.b>x.t,2\nx.b>x.t,3","G,1\nF,a/b","G,1\nT,b.c\nF,c.d",
                "15,1\na.b+c.d>e.f,1","G,1\nF,org.name\t","G,1\nT,org.a\n"})
            reject(()->Rules.parse(bad));
        Rules full=new Rules();
        for(int i=0;i<Rules.LIMIT;i++)full.put(X,"org.app.n"+i,Rules.BLOCK);
        String before=full.encode();
        reject(()->full.put(X,J,Rules.BLOCK));
        ok(before.equals(full.encode()));
        full.put(X,"org.app.n0",Rules.ASK);
        ok(full.groups().size()==Rules.LIMIT && full.decide(X,"org.app.n0")==Rules.ASK);
        List<String> huge=new ArrayList<>();
        for(int i=0;i<1000;i++)huge.add("app."+"x".repeat(180)+i);
        reject(()->full.withWhitelist(false,huge));
        reject(()->new Rules().revise(null,new Rules.Group(huge,Set.of(T),Rules.ASK)));
        reject(()->full.withWhitelist(true,Set.of("*")));
        reject(()->new Rules.Group(Set.of("*",X),Set.of(J),Rules.ASK));
        reject(()->new Rules.Group(Set.of(X),Set.of(X),Rules.ASK));
        reject(()->new Rules.Group(Set.of(),Set.of(X),Rules.ASK));
        reject(()->new Rules.Group(Set.of(X),Set.of(),Rules.ASK));
    }
    public static void main(String[] args) {
        migration();
        precedence();
        differential();
        limits();
        System.out.println("PASS "+checks+" assertions including 32 legacy switch/mode combinations and 1000 group changes");
    }
}

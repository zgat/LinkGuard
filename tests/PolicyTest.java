// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class PolicyTest {
    static final String X=Rules.THUNDER,J=Rules.JD,U="openapp.jdmobile://virtual?params=test";
    static final String V="android.intent.action.VIEW";
    static final String[] groups={Rules.STOCK,Rules.EDGE,Rules.CHROME,X};
    static int count;
    static Policy policy(Rules r,String top) {
        Policy p=new Policy(new HashSet<>(Arrays.asList("com.vendor.settings", Rules.STOCK)), "com.example.home",r);
        p.foreground(top);return p;
    }
    static Policy.Request link(String from,String to,String uri){
        return new Policy.Request(from,to,V,uri,"page1",null,null);
    }
    static void ok(boolean result) {
        count++;
        if(!result) throw new AssertionError("case "+count);
    }
    static void rejects(String raw){
        try{Rules.parse(raw);throw new AssertionError("accepted invalid config");}
        catch(IllegalArgumentException expected){ok(true);}
    }
    public static void main(String[] args)throws Exception{
        for(int mask=0;mask<16;mask++)for(int mode=1;mode<=2;mode++)for(int bit=0;bit<4;bit++){
            Rules r=Rules.parse(mask+","+mode);
            String from=groups[bit];
            int result=policy(r,from).start(link(from,J,U),100);
            ok((mask&(1<<bit))==0 ? result==Policy.PASS : mode==1?result>0:result==Policy.DENY);
        }
        Rules r=new Rules();
        for(String from:new String[]{X,Rules.EDGE,Rules.CHROME,Rules.STOCK,"com.example.from"}){
            for(String uri:new String[]{"https://example.com","http://example.org",U,"intent://x","taobao://item","ALIPAYS://demo"})
                ok(policy(r,from).start(link(from,J,uri),0)>0);
            for(String uri:new String[]{"file:///sdcard/x","content://x","tel:1","sms:1","package:com.android","invalid","data:text/plain,hi","","javascript:1"})
                ok(policy(r,from).start(link(from,J,uri),1)==0);
            for(String target:new String[]{from,"com.android.systemui","com.vendor.settings","android","com.example.home","com.android.settings",null})
                ok(policy(r,from).start(link(from,target,U),2)==0);
        }
        for(String from:new String[]{"com.vendor.settings","com.example.home","com.android.launcher",null})
            ok(policy(r,from).start(link(from,J,U),100)==0);
        Policy p=policy(r,X);
        Policy.Request x=link(X,J,U);
        ok(p.start(new Policy.Request(X,J,"android.intent.action.MAIN","","",null,null),3)==0);
        int id=p.start(x,10); ok(id>0);
        ok(!p.answer(id+1,true,11));
        ok(p.start(x,12)==Policy.DENY);
        ok(p.start(link(X,"org.other",U),13)==Policy.DENY);
        ok(p.answer(id,false,14));ok(!p.answer(id,true,15));
        id=p.start(x,20);ok(id>0);
        ok(!p.answer(id,true,20+Policy.QUESTION_MS));
        id=p.start(x,21000);ok(p.answer(id,true,21001));
        ok(p.start(x,21001+Policy.GRANT_MS)>0);
        for(Policy.Request changed:new Policy.Request[]{
            link(X,J,U+"x"),link(X,"org.other",U),new Policy.Request(X,J,V,U,"page2",null,null),
            new Policy.Request(X,J,V,U,"page1","image/png",null),
            new Policy.Request(X,J,"org.other",U,"page1",null,null),
            new Policy.Request(X,J,V,U,"page1",null,Collections.singleton("android.intent.category.BROWSABLE"))}){
            p=policy(r,X); id=p.start(x,10);ok(p.answer(id,true,20));ok(p.start(changed,55)>0);
        }
        p=policy(r,X);id=p.start(x,100);ok(p.answer(id,true,110));
        p.foreground("com.example.home");p.foreground(X);ok(p.start(x,200)>0);
        p.foreground(null);ok(!p.answer(id,true,250));ok(p.start(x,300)==0);
        r.put("*",J,Rules.ALLOW);r.put(X,J,Rules.BLOCK);
        ok(policy(r,X).start(x,4)==Policy.DENY);
        ok(policy(r,Rules.EDGE).start(link(Rules.EDGE,J,U),5)==Policy.PASS);
        r=r.withWhitelist(true,Collections.singleton(X));r.put(X,J,Rules.ASK);ok(policy(r,X).start(x,1)>0);
        ok(Rules.parse(r.encode()).encode().equals(r.encode()));
        for(String bad:new String[]{"", "16,1","0,3","15,1\nbad","15,1\na.b>a.b,1","15,2\n*>a.c,5","1,1\na.a>b.b,1\na.a>b.b,2","15,1\n*>x.x;cmd,1"}) rejects(bad);
        Rules dynamic=new Rules();
        dynamic.put(X,"*",Rules.BLOCK);
        // This package did not exist when the policy was created.
        Policy active=policy(dynamic,X);
        String future="org.later.installed";
        ok(active.start(link(X,future,"newapp://page"),22)==Policy.DENY);
        for(String excluded:List.of(X,"android","com.vendor.settings","com.example.home","com.android.settings"))
            ok(active.start(link(X,excluded,U),23)==Policy.PASS);
        ok(active.start(link(X,future,"content://example"),24)==Policy.PASS);
        Policy.Request bareMain=new Policy.Request(X,future,"android.intent.action.MAIN","","",null,null);
        // No component or package is ambiguous on its own. Here the same target
        // already had a link denied at t=22, so the immediate fallback must stop.
        ok(policy(dynamic,X).start(bareMain,25)==Policy.PASS);
        ok(active.start(bareMain,25)==Policy.DENY);
        ok(active.start(bareMain,22+Policy.FALLBACK_MS)==Policy.PASS);
        dynamic.put(X,future,Rules.ASK);
        ok(policy(dynamic,X).start(link(X,future,U),26)>0);
        dynamic.put("*","*",Rules.BLOCK);
        ok(policy(dynamic,Rules.EDGE).start(link(Rules.EDGE,future,U),27)==Policy.DENY);
        ok(policy(dynamic,"com.example.home").start(link("com.example.home",future,U),28)==Policy.PASS);
        ok(policy(dynamic,Rules.EDGE).start(link(Rules.EDGE,"com.vendor.settings",U),29)==Policy.PASS);
        final Policy concurrent=policy(r,X);
        int first=concurrent.start(x,100);
        ok(concurrent.answer(first,true,101));
        ExecutorService pool=Executors.newFixedThreadPool(8);
        AtomicInteger allows=new AtomicInteger(), question=new AtomicInteger();
        for(int i=0;i<80;i++)pool.execute(()->{
            int n=concurrent.start(x,102);
            if(n==Policy.GRANTED)allows.incrementAndGet();
            else if(n>0)question.incrementAndGet();
        });
        pool.shutdown();ok(pool.awaitTermination(4,TimeUnit.SECONDS));
        ok(allows.get()==1 && question.get()==1);
        System.out.println("PASS "+count+" policy checks; concurrent one-shot 1/80");
    }
}

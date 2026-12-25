// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Replay competes with the original app for the same allowance. No real apps are launched. */
public final class ReplayTest {
    static final String SOURCE="tv.danmaku.bili", DEST="com.tencent.mm", APP="local.linkguard.app";
    static final String PAGE=DEST+"/com.example.Entry", VIEW=Replay.VIEW;
    static final String URI="https://example.org/path?a=1&b=%E4%B8%AD#fragment";
    static final Set<String> PUBLIC=Set.of(Replay.BROWSABLE);
    static final Policy.Request LINK=link(URI);
    static int checks;

    static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }
    static Policy.Request link(String uri) {
        return new Policy.Request(SOURCE,DEST,VIEW,uri,PAGE,null,null);
    }
    static Policy policy() {
        Policy p=new Policy(Set.of(),"org.example.launcher",new Rules());
        p.foreground(SOURCE);
        return p;
    }
    static Policy.Request approve(Policy p) {
        int id=p.start(LINK,1);
        check(id>0 && p.canReplay(id,2),"missing offer");
        check(!p.canReplay(id+1,2) && p.allowReplay(id+1,"token",3)==null,"wrong question");
        Policy.Request replay=p.allowReplay(id,"token",4);
        check(replay!=null && !p.answer(id,true,4) && p.allowReplay(id,"again",4)==null,"duplicate answer");
        check(URI.equals(replay.uri) && PAGE.equals(replay.component) && DEST.equals(replay.targetPackage)
                && replay.categories.equals(PUBLIC) && replay.identifier.equals(Replay.PREFIX+"token")
                && VIEW.equals(replay.action) && replay.type.isEmpty(),"wrong reconstructed link");
        return replay;
    }
    static void candidates() {
        for (String uri:List.of(URI,"http://example.org","weixin://dl/business/?t=example",
                "openapp.jdmobile://virtual?params=%7B%7D","example://item/1"))
            check(Replay.eligible(link(uri)),"public link "+uri);
        for (String uri:List.of("","about:blank","content://x","file://host/file","data://x",
                "javascript://x","android.resource://x","sms://x","intent://x#Intent;end",
                "ANDROID-APP://x","tel://x","package://x","https://user:pass@example.org",
                "https:///go","https://x:99999","https://x/invalid%","https://x/\n",
                "https://x/\\a","https://x/"+"a".repeat(32769))) {
            check(!Replay.eligible(link(uri)),"unsafe URI");
        }
        for (Policy.Request r:List.of(
                new Policy.Request(SOURCE,DEST,VIEW,null,PAGE,null,null),
                new Policy.Request(SOURCE,DEST,"android.intent.action.MAIN",null,PAGE,null,null),
                new Policy.Request(SOURCE,DEST,"org.example.LOGIN",URI,PAGE,null,null),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,"image/png",null),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,null,Set.of("org.example.AUTH")),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,null,null,DEST,"special"),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,null,null,"org.other",null),
                new Policy.Request(SOURCE,DEST,VIEW,URI,"org.other/.Entry",null,null),
                new Policy.Request(SOURCE,DEST,VIEW,URI,"",null,null))) {
            Policy p=policy();
            int id=p.start(r,1);
            check(id>0 && !p.canReplay(id,2) && p.allowReplay(id,"token",2)==null,"unsafe offer");
            check(p.answer(id,true,3) && p.start(r,4)==Policy.GRANTED,"manual fallback broken");
        }
        Policy p=policy();
        p.foreground(APP);
        Policy.Request test=new Policy.Request(APP,Rules.CHROME,VIEW,"about:blank",Rules.CHROME+"/.Test",
                null,null,Rules.CHROME,null);
        int id=p.start(test,1);
        Policy.Request replay=p.allowReplay(id,"test",2);
        check(replay!=null && replay.categories.isEmpty() && p.start(replay,3)==Policy.GRANTED,"Chrome test");
        check(!Replay.blankTest(SOURCE,Rules.CHROME,"about:blank"),"external test");
    }
    static void timing() {
        for (boolean callerFirst:new boolean[]{true,false}) {
            Policy p=policy();
            Policy.Request replay=approve(p);
            check(p.start(callerFirst ? LINK : replay,5)==Policy.GRANTED,"winner");
            check(p.start(callerFirst ? replay : LINK,6)==Policy.DENY,"double open or second prompt");
            check(p.start(replay,7)==Policy.DENY,"marker reused");
            check(p.start(LINK,5+Policy.DUPLICATE_MS)>0,"new user tap suppressed");
        }
        Policy p=policy();
        int id=p.start(LINK,0);
        check(p.answer(id,false,1) && p.allowReplay(id,"token",2)==null,"Keep blocking");
        p=policy();
        id=p.start(LINK,0);
        check(p.allowReplay(id,"token",Policy.QUESTION_MS)==null,"expired prompt");
        p=policy();
        Policy.Request replay=approve(p);
        check(p.start(replay,4+Policy.GRANT_MS)==Policy.DENY,"expired grant");
        check(p.start(LINK,4+Policy.GRANT_MS)>0,"expired manual grant");
        p=policy();
        replay=approve(p);
        check(p.start(LINK,3+Policy.GRANT_MS)==Policy.GRANTED,"failed resolution needs fallback");
        check(p.start(replay,3+Policy.GRANT_MS)==Policy.DENY,"late callback");
        for (String top:new String[]{null,"org.other"}) {
            p=policy();
            replay=approve(p);
            p.foreground(top);
            check(p.start(replay,5)==Policy.DENY,"stale synthetic launch");
            p.foreground(SOURCE);
            check(p.start(replay,6)==Policy.DENY && p.start(LINK,7)>0,"grant survived switch");
        }
    }
    static void identity() {
        Policy p=policy();
        Policy.Request r=approve(p);
        String token=r.identifier;
        for (Policy.Request altered:List.of(
                new Policy.Request("org.other",DEST,VIEW,URI,PAGE,null,PUBLIC,DEST,token),
                new Policy.Request(SOURCE,"org.other",VIEW,URI,PAGE,null,PUBLIC,DEST,token),
                new Policy.Request(SOURCE,DEST,VIEW,URI+"x",PAGE,null,PUBLIC,DEST,token),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE+"x",null,PUBLIC,DEST,token),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,null,null,DEST,token),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,null,PUBLIC,null,token),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,null,PUBLIC,DEST,token+"x"),
                new Policy.Request(SOURCE,DEST,VIEW,URI,PAGE,"image/png",PUBLIC,DEST,token),
                new Policy.Request(SOURCE,DEST,"other",URI,PAGE,null,PUBLIC,DEST,token))) {
            check(p.start(altered,6)==Policy.DENY,"modified synthetic launch");
        }
        check(p.start(r,7)==Policy.GRANTED,"valid replay lost");
        check(p.start(link(URI+"x"),8)>0,"different link silenced");
        p=policy();
        r=approve(p);
        check(p.start(link("https://other.example.org/page"),5)>0 && p.start(r,6)==Policy.DENY,"superseded replay");
        ShadeState shade=new ShadeState();
        p=new Policy(Set.of(),"org.example.launcher",new Rules(),shade);
        p.foreground(SOURCE);
        r=approve(p);
        shade.interactive(true);
        shade.update(ShadeState.Surface.PANEL,10777,5);
        check(p.start(LINK,6)==Policy.FROM_SHADE && p.start(r,7)==Policy.DENY,"shade reused grant");
    }
    static void retrySetting() {
        Policy.Request mini=new Policy.Request(SOURCE,DEST,null,null,PAGE,null,null);
        for (boolean banners:new boolean[]{true,false}) {
            Policy p=new Policy(Set.of(),"org.example.launcher",new Rules(),new ShadeState(),false,banners);
            p.foreground(SOURCE);
            check(p.approvalMs()==Replay.DELIVERY_MS && p.approvalMs()<Policy.GRANT_MS,"retry timer still active");
            int id=p.start(mini,1);
            check(id>0 && !p.canReplay(id,2),"opaque mini program must stay opaque");
            check(!p.answer(id,true,3) && !p.waiting(id,4),"old approval armed a retry");
            check(p.start(mini,5)==Policy.DENY,"opaque retry after stale approval");
            id=p.start(mini,4000);
            check(id>0 && p.answer(id,false,4001) && p.start(mini,4010)==Policy.DENY,"blocked prompt dismissed");
            p=new Policy(Set.of(),"org.example.launcher",new Rules(),new ShadeState(),false,banners);
            p.foreground(SOURCE);
            Policy.Request tagged=approve(p);
            check(p.start(LINK,5)==Policy.DENY,"automatic retry took the UI request");
            check(p.start(tagged,6)==Policy.GRANTED,"direct link unavailable with retries disabled");
            check(p.start(tagged,7)==Policy.DENY && p.start(LINK,8)==Policy.DENY,"duplicate approval");
            p=new Policy(Set.of(),"org.example.launcher",new Rules(),new ShadeState(),false,banners);
            p.foreground(SOURCE);
            tagged=approve(p);
            check(p.start(LINK,3+Replay.DELIVERY_MS)==Policy.DENY,"manual fallback during UI delivery");
            check(p.start(tagged,4+Replay.DELIVERY_MS)==Policy.DENY,"expired UI request allowed");
            check(p.start(LINK,5+Replay.DELIVERY_MS)>0,"failed resolution left a 10-second retry");
            p=new Policy(Set.of(),"org.example.launcher",new Rules(),new ShadeState(),false,banners);
            p.foreground(SOURCE);
            tagged=approve(p);
            p.foreground(null);
            check(p.start(tagged,5)==Policy.DENY,"lock retained a tagged grant");
            Rules trusted=new Rules();
            trusted.put(SOURCE,DEST,Rules.ALLOW);
            p=new Policy(Set.of(),"org.example.launcher",trusted,new ShadeState(),false,banners);
            p.foreground(SOURCE);
            check(p.start(mini,1)==Policy.PASS && p.start(LINK,2)==Policy.PASS,"retry setting changed explicit allow");
        }
    }
    static void race() throws Exception {
        Policy p=policy();
        Policy.Request replay=approve(p);
        ExecutorService pool=Executors.newFixedThreadPool(8);
        CountDownLatch go=new CountDownLatch(1);
        AtomicInteger granted=new AtomicInteger(),denied=new AtomicInteger();
        for (int i=0;i<80;i++) {
            Policy.Request r=i%2==0 ? LINK : replay;
            pool.submit(() -> {
                go.await();
                int decision=p.start(r,10);
                if (decision==Policy.GRANTED) granted.incrementAndGet();
                if (decision==Policy.DENY) denied.incrementAndGet();
                return null;
            });
        }
        go.countDown();
        pool.shutdown();
        check(pool.awaitTermination(4,TimeUnit.SECONDS) && granted.get()==1 && denied.get()==79,"retry race");
    }
    public static void main(String[] args) throws Exception {
        candidates();
        timing();
        identity();
        retrySetting();
        race();
        System.out.println("PASS "+checks+" replay checks, one allowance across 80 competing launches");
    }
}

// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** No real sign-in codes, browser, scanner or network are used. */
public final class RetryScopeTest {
    private static final String APP="local.linkguard.app", SOURCE="org.example.scanner", TO=Rules.CHROME;
    private static final String ENTRY=TO+"/com.google.android.apps.chrome.IntentDispatcher";
    private static final String TAB=TO+"/org.chromium.chrome.browser.ChromeTabbedActivity";
    private static final String BASE="https://login.tailscale.com/a/";
    private static final String OLD=BASE+"mockKey_123", NEW=BASE+"another-Key456";
    private static final String SITE="https://example.org";
    private static int checks;
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }
    private static Policy policy(String top,boolean retry,boolean domain) {
        Policy p=new Policy(Set.of(),"org.example.launcher",new Rules(),new ShadeState(),retry,true,domain);
        p.foreground(top);
        return p;
    }
    private static Policy.Request link(String uri) {
        return new Policy.Request(SOURCE,TO,Replay.VIEW,uri,ENTRY,null,null,TO,null);
    }
    private static Policy.Request forward(Policy.Request r,String from,String uri,String component) {
        return new Policy.Request(from,r.to,r.action,uri,component,r.type,r.categories,r.targetPackage,r.identifier);
    }
    private static Policy.Request arm(Policy p,Policy.Request request) {
        int id=p.start(request,10);
        check(id>0,"initial launch must prompt");
        Policy.Request out=p.allowReplay(id,"random-test-marker",11);
        check(out!=null,"expected a verified replay");
        return out;
    }
    private static void handoff() {
        for (boolean changedTop:new boolean[]{false,true}) {
            for (boolean retry:new boolean[]{false,true}) {
                for (String uri:List.of("about:blank",OLD)) {
                    String from=uri.equals("about:blank") ? APP : SOURCE;
                    Policy p=policy(from,retry,true);
                    Policy.Request original=new Policy.Request(from,TO,Replay.VIEW,uri,ENTRY,null,null,TO,null);
                    Policy.Request out=arm(p,original);
                    check(p.start(forward(out,from,uri,TAB),12)==Policy.DENY,"no continuation before entry");
                    check(p.start(out,13)==Policy.GRANTED,"dispatcher");
                    if (changedTop) p.foreground(TO);
                    String top=p.front();
                    Policy.Request tab=forward(out,top,uri,TAB);
                    check(p.start(forward(out,top,uri,ENTRY),14)==Policy.DENY,"do not reopen entry");
                    check(p.start(forward(out,top,NEW,TAB),16)==Policy.DENY,"no dynamic data on tagged handoff");
                    check(p.start(forward(out,top,uri,"org.other/.Page"),17)==Policy.DENY,"foreign component");
                    check(p.start(forward(out,"org.other",uri,TAB),18)==Policy.DENY,"changed source");
                    check(p.start(new Policy.Request(top,TO,Replay.VIEW,uri,TAB,null,out.categories,TO,
                            out.identifier+"x"),19)==Policy.DENY,"different identifier");
                    check(p.start(new Policy.Request(top,TO,Replay.VIEW,uri,TAB,null,out.categories,
                            "org.other",out.identifier),20)==Policy.DENY,"foreign package");
                    check(p.start(new Policy.Request(top,TO,Replay.VIEW,uri,TAB,"image/png",out.categories,
                            TO,out.identifier),21)==Policy.DENY,"changed MIME type");
                    check(p.start(new Policy.Request(top,TO,Replay.VIEW,uri,TAB,null,Set.of("extra"),
                            TO,out.identifier),22)==Policy.DENY,"changed categories");
                    check(p.start(tab,55)==Policy.PASS,"forwarded tab 42 ms after entry");
                    check(p.start(tab,56)==Policy.DENY,"second handoff");
                }
            }
        }
        for (String state:new String[]{"timeout","lock","other","newPrompt","manual"}) {
            Policy p=policy(SOURCE,true,true);
            Policy.Request out=arm(p,link(OLD));
            check(p.start(state.equals("manual")?link(NEW):out,12)==Policy.GRANTED,"handoff setup");
            if (state.equals("lock")) p.foreground(null);
            if (state.equals("other")) p.foreground("org.other");
            if (state.equals("newPrompt")) check(p.start(link(SITE),13)>0,"new question");
            p.foreground(SOURCE);
            check(p.start(forward(out,SOURCE,OLD,TAB),state.equals("timeout")?12+Policy.DUPLICATE_MS:14)
                    ==Policy.DENY,"stale continuation "+state);
        }
    }
    private static void domains() {
        check(Replay.sameWebOrigin(OLD,NEW),"new Tailscale code");
        check(Replay.sameWebOrigin(OLD,"HTTPS://LOGIN.TAILSCALE.COM:443/other?foo=a#part"),"HTTPS default port");
        check(Replay.sameWebOrigin("http://example.org/x","http://example.org:80/?q=1"),"HTTP default port");
        check(Replay.sameWebOrigin("https://example.org:8443/qr/a","https://example.org:8443/login/b"),"same explicit port");
        check(Replay.sameWebOrigin(SITE+"/t/x?code=01#x",SITE+"/u/y?code=02#y"),"QR changes everything after host");
        for (String other:List.of("https://tailscale.com/a/abc","https://sub.login.tailscale.com/a/xyz",
                "https://login.tailscale.com.evil.example/a/login","https://login.tailscale.com:444/a/new",
                "https://login.tailscale.com@other.org/a/abc","https://user@login.tailscale.com/a/abc",
                "https://login.tailscale.com./a/new","https://login.tailscale.com:/a/new",
                "http://login.tailscale.com/a/abc","weixin://login.tailscale.com/a/abc",
                "https:login.tailscale.com","https:///login.tailscale.com","//login.tailscale.com",
                "https://login.tailscale.com\\@example.org/","https://login.tailscale.com%40evil.org/",
                "https://login.tailscale.com:99999/a/b","https://login.tailscale.com:0/a/b",
                BASE+"bad%","",BASE+"a".repeat(32768))) {
            check(!Replay.sameWebOrigin(OLD,other),"changed or malformed origin");
            check(!Replay.sameWebOrigin(other,NEW),"invalid original origin");
        }
        for (String prefix:List.of("weixin://dl/business/?t=","intent://example.com/","about:",
                "https://user@example.org/","https://example.org:65536/","https://example.org:0/"))
            check(!Replay.sameWebOrigin(prefix+"a",prefix+"b"),"non-web or invalid origin");
    }
    private static void scope() {
        check(Policy.GRANT_MS==10000,"ten seconds from approval");
        Policy defaults=new Policy(Set.of(),"org.example.launcher",new Rules());
        check(defaults.sameDomain,"default mode");
        for (boolean domain:new boolean[]{true,false}) {
            for (String uri:List.of(OLD,NEW,"https://login.tailscale.com/next?qr=different",
                    "https://login.tailscale.com.evil.example/","https://tailscale.com/","http://login.tailscale.com/")) {
                Policy p=policy(SOURCE,true,domain);
                Policy.Request out=arm(p,link(OLD));
                boolean matches=uri.equals(OLD) || (domain && uri.startsWith("https://login.tailscale.com/"));
                int choice=p.start(link(uri),10010);
                check(matches?choice==Policy.GRANTED:choice>0,"scope comparison");
                check(p.start(out,10010)==Policy.DENY,"late direct request cannot reuse a grant");
            }
            Policy p=policy(SOURCE,true,domain);
            Policy.Request r=arm(p,link(OLD));
            check(p.start(link(OLD),10011)>0 && p.start(r,10012)==Policy.DENY,"exact expiry");
            p=policy(SOURCE,true,domain);
            int id=p.start(link("weixin://dl/business/?t=first"),1);
            check(p.answer(id,true,2) && p.start(link("weixin://dl/business/?t=next"),3)>0,"opaque link stays exact");
            p=policy(SOURCE,true,domain);
            id=p.start(link(OLD),1);
            check(p.answer(id,true,2),"manual retry allowed");
            p.foreground(null);
            p.foreground(SOURCE);
            check(p.start(link(NEW),3)>0,"screen lock clears pending grant");
            p=policy(SOURCE,false,domain);
            r=arm(p,link(OLD));
            check(p.start(link(NEW),12)>0 && p.start(r,13)==Policy.DENY,"disabled retry never widens a link");
        }
    }
    private static void promptDeadline() {
        check(Policy.QUESTION_MS==10000,"ten-second decision deadline");
        long start=500, deadline=start+10000;
        for (boolean retry:new boolean[]{true,false}) {
            Policy p=policy(SOURCE,retry,true);
            int id=p.start(link(OLD),start);
            check(id>0 && p.waiting(id,deadline-1),"decision open before deadline");
            check(p.start(link(NEW),deadline-1)==Policy.DENY,"retries do not reset the countdown");
            check(!p.answer(id,true,deadline),"no approval at deadline");
            check(p.allowReplay(id,"late",deadline+1)==null,"no replay after timeout");
            int next=p.start(link(OLD),deadline+2);
            check(next>0 && next!=id,"timeout gives no permission");
            check(!p.answer(id,false,deadline+3) && p.waiting(next,deadline+3),
                    "late timeout cannot dismiss a new prompt");
            check(p.answer(next,false,deadline+4) && p.start(link(NEW),deadline+5)>0,
                    "manual denial gives no permission");
        }
        Policy p=policy(SOURCE,true,true);
        int id=p.start(link(OLD),start);
        check(p.answer(id,true,deadline-1),"approval one millisecond before deadline");
        p.expire(deadline+30);
        check(p.start(link(NEW),deadline-1+9999)==Policy.GRANTED,"fresh retry window after late approval");
        check(p.start(link(OLD),deadline-1+9999)>0,"late approval is still single-use");
    }
    private static void limits() {
        for (String kind:List.of("retry","expired","denied","disabled","different","switch","exactOnly")) {
            boolean retry=!kind.equals("disabled");
            Policy p=policy(SOURCE,retry,!kind.equals("exactOnly"));
            int id=p.start(link(OLD),1);
            check(id>0,"prompt before approval");
            if (kind.equals("denied")) check(p.answer(id,false,2),"decline");
            else check(p.allowReplay(id,"delivery",2)!=null,"prepare");
            if (kind.equals("switch")) { p.foreground("org.other"); p.foreground(SOURCE); }
            int result=p.start(link(kind.equals("different")?SITE+"/login?code=xyz":NEW),
                    kind.equals("expired")?2+Policy.GRANT_MS:1+Policy.GRANT_MS);
            check(kind.equals("retry") ? result==Policy.GRANTED : result>0,"retry limit "+kind);
        }
        Policy p=policy(SOURCE,true,true);
        int id=p.start(link(OLD),1);
        check(p.answer(id,true,2) && p.start(link(NEW),3)==Policy.GRANTED,"manual fallback");
        check(p.start(link(BASE+"third"),4)>0,"manual allowance cannot repeat");
        for (Policy.Request other:List.of(
                new Policy.Request(SOURCE,TO,Replay.VIEW,NEW,TAB,null,null,TO,null),
                new Policy.Request(SOURCE,TO,Replay.VIEW,NEW,ENTRY,null,null,TO,"other"),
                new Policy.Request(SOURCE,TO,Replay.VIEW,NEW,ENTRY,null,null),
                new Policy.Request(SOURCE,TO,Replay.VIEW,NEW,ENTRY,null,Set.of(Replay.BROWSABLE),TO,null),
                new Policy.Request(SOURCE,"org.other",Replay.VIEW,NEW,"org.other/.Page",null,null))) {
            p=policy(SOURCE,true,true);
            arm(p,link(OLD));
            check(p.start(other,12)>0,"different launch identity");
        }
    }
    private static void race() throws Exception {
        Policy p=policy(SOURCE,true,true);
        Policy.Request replay=arm(p,link(OLD));
        ExecutorService pool=Executors.newFixedThreadPool(8);
        CountDownLatch go=new CountDownLatch(1);
        AtomicInteger allowed=new AtomicInteger(),denied=new AtomicInteger(),asked=new AtomicInteger();
        for (int i=0;i<80;i++) {
            Policy.Request launch=i%2==0?replay:link(NEW);
            pool.submit(()->{
                go.await();
                int result=p.start(launch,12);
                if (result==Policy.GRANTED) allowed.incrementAndGet();
                if (result==Policy.DENY) denied.incrementAndGet();
                if (result>0) asked.incrementAndGet();
                return null;
            });
        }
        go.countDown();
        pool.shutdown();
        check(pool.awaitTermination(5,TimeUnit.SECONDS) && allowed.get()==1 && denied.get()+asked.get()==79 && asked.get()<=1,
                "direct launch and automatic retries share one grant");
    }
    public static void main(String[] args) throws Exception {
        handoff();
        domains();
        scope();
        promptDeadline();
        limits();
        race();
        System.out.println("PASS "+checks+" browser handoff, prompt timeout and retry checks, one grant per 80 competing requests");
    }
}

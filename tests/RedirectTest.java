// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Synthetic launch sequences. No application, real link or device is opened. */
public final class RedirectTest {
    private static final String SOURCE="tv.danmaku.bili", WX="com.tencent.mm", HOME="org.example.home";
    private static final String VIEW="android.intent.action.VIEW", MAIN="android.intent.action.MAIN";
    private static final String LAUNCHER="android.intent.category.LAUNCHER";
    private static int count;

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
        count++;
    }
    private static Policy policy(Rules r,String top) {
        Policy p=new Policy(Set.of("org.example.system"),HOME,r);
        p.foreground(top);
        return p;
    }
    private static Policy.Request link(String from,String to) {
        return new Policy.Request(from,to,VIEW,"example://open",to+"/.DeepLink",null,null);
    }
    private static Policy.Request direct(String from,String to,String action) {
        return new Policy.Request(from,to,action,null,to+"/.Entry",null,
                MAIN.equals(action)?Set.of(LAUNCHER):null);
    }
    private static void sequences() {
        for (String source:new String[]{SOURCE,"org.example.reader"}) {
            for (String dest:new String[]{WX,Rules.JD,"org.example.shop"}) {
                for (String action:new String[]{MAIN,VIEW,null,"org.example.OPEN"}) {
                    Policy p=policy(new Rules(),source);
                    Policy.Request initial=link(source,dest), fallback=direct(source,dest,action);
                    int id=p.start(initial,100);
                    check(id>0,"link should prompt");
                    check(p.start(fallback,101)==Policy.DENY,"no-data launch escaped while asking: "+action);
                    check(p.waiting(id,102),"fallback replaced original question");
                    check(p.answer(id,false,500),"Keep blocking");
                    check(p.start(fallback,501)==Policy.DENY,"no-data launch escaped after rejection");
                    check(p.start(initial,502)>0,"new link tap should still prompt");
                    Rules block=new Rules();
                    block.put(source,Rules.ALL,Rules.BLOCK);
                    p=policy(block,source);
                    check(p.start(fallback,20)==Policy.DENY,"All apps rule missed direct start");
                    check(p.start(initial,21)==Policy.DENY,"All apps rule missed link");
                    block.put(source,dest,Rules.ALLOW);
                    check(policy(block,source).start(fallback,30)==Policy.PASS,"specific allow was ignored");
                }
            }
        }
    }

    private static void scope() {
        Rules all=new Rules();
        all.put(Rules.ALL,Rules.ALL,Rules.BLOCK);
        String page=WX+"/.Entry";
        for (String action:new String[]{"SEND","SEND_MULTIPLE","CHOOSER","DIAL","CALL","PICK",
                "GET_CONTENT","SENDTO","CREATE_DOCUMENT","OPEN_DOCUMENT","MAIN_SELECTOR"}) {
            check(policy(all,SOURCE).start(direct(SOURCE,WX,"android.intent.action."+action),0)==Policy.PASS,
                    "unrelated platform action "+action);
        }
        Policy p=policy(all,SOURCE);
        check(p.start(link(SOURCE,WX),10)==Policy.DENY,"global block");
        for (String uri:new String[]{"tel:1","sms:1","file:///example","content://sample","package:app",
                "javascript:example","data:text/plain,hello","unknown","a".repeat(32769)}) {
            check(p.start(new Policy.Request(SOURCE,WX,VIEW,uri,page,null,null),20)==Policy.PASS,
                    "local or invalid URI treated as direct");
        }
        check(p.start(new Policy.Request(SOURCE,WX,VIEW,null,page,"image/png",null),21)==Policy.PASS,"media");
        check(p.start(new Policy.Request(SOURCE,WX,MAIN,null,page,null,Set.of("android.intent.category.HOME")),22)
                ==Policy.PASS,"home category");
        check(p.start(new Policy.Request(SOURCE,WX,VIEW,null,"org.other/.Wrong",null,null),23)
                ==Policy.PASS,"wrong component");
        check(p.start(direct(SOURCE,SOURCE,MAIN),23)==Policy.PASS,"same app");
        for (String excluded:new String[]{HOME,"android","com.android.systemui","org.example.system",null}) {
            check(policy(all,excluded).start(direct(excluded,WX,MAIN),1)==Policy.PASS,"excluded source");
            check(policy(all,SOURCE).start(direct(SOURCE,excluded,MAIN),1)==Policy.PASS,"excluded target");
        }
        Rules white=new Rules().withWhitelist(true,Set.of(SOURCE));
        check(policy(white,SOURCE).start(direct(SOURCE,WX,MAIN),0)==Policy.PASS,"source allowlist");
        white.put(SOURCE,WX,Rules.BLOCK);
        check(policy(white,SOURCE).start(direct(SOURCE,WX,null),0)==Policy.DENY,"specific over allowlist");
        Rules allowed=new Rules().withWhitelist(false,Set.of(WX));
        p=policy(allowed,SOURCE);
        check(p.start(link(SOURCE,Rules.JD),1)>0,"other app prompt");
        check(p.start(direct(SOURCE,WX,VIEW),2)==Policy.PASS,"target allowlist while asking");
        check(p.start(direct(SOURCE,Rules.JD,null),3)==Policy.DENY,"other direct fallback");
        check(policy(new Rules(),SOURCE).start(direct(SOURCE,WX,"example.AUTH"),1)==Policy.PASS,
                "unrelated custom hand-off without a rule");
        for (String action:new String[]{MAIN,VIEW,null}) {
            check(policy(new Rules(),SOURCE).start(direct(SOURCE,WX,action),1)>0,
                    "standalone direct launch should ask");
        }
        check(policy(new Rules(),SOURCE).start(new Policy.Request(SOURCE,WX,MAIN,null,"",null,
                Set.of(LAUNCHER),WX,null),0)>0,"package-scoped launcher");
    }

    private static void timingAndPermits() {
        Policy.Request link=link(SOURCE,WX), launch=direct(SOURCE,WX,MAIN);
        Policy.Request opaque=direct(SOURCE,WX,"org.example.OPEN");
        Policy.Request bare=new Policy.Request(SOURCE,WX,null,null,null,null,null);
        Policy p=policy(new Rules(),SOURCE);
        int id=p.start(link,1);
        check(p.start(bare,2)==Policy.DENY,"stripped fallback while asking");
        check(p.answer(id,false,10),"decline");
        check(p.start(bare,11)==Policy.DENY,"stripped fallback after refusal");
        check(p.start(opaque,10+Policy.FALLBACK_MS-1)==Policy.DENY,"last fallback millisecond");
        check(p.start(opaque,10+Policy.FALLBACK_MS)==Policy.PASS,"fallback window must not slide");
        check(p.start(launch,20+Policy.FALLBACK_MS)>0,"main launch after refusal window");
        p=policy(new Rules(),SOURCE);
        id=p.start(link,1);
        check(!p.answer(id,true,1+Policy.QUESTION_MS),"expired question");
        check(p.start(opaque,2+Policy.QUESTION_MS)==Policy.DENY,"timeout behaves like refusal");
        p=policy(new Rules(),SOURCE);
        p.start(link,10);
        check(p.start(opaque,10+Policy.QUESTION_MS+Policy.FALLBACK_MS)==Policy.PASS,"late expiry");
        p=policy(new Rules(),SOURCE);
        id=p.start(link,20);
        check(p.answer(id,false,21),"reject before source change");
        p.foreground(null);
        p.foreground(SOURCE);
        check(p.start(opaque,22)==Policy.PASS,"refusal survived lock");
        p=policy(new Rules(),SOURCE);
        id=p.start(link,100);
        check(p.answer(id,true,101),"allow link");
        check(p.start(launch,102)>0,"grant matched a different launch");
        p=policy(new Rules(),SOURCE);
        id=p.start(launch,1);
        check(id>0 && p.answer(id,true,5),"allow direct start");
        check(p.start(launch,6)==Policy.GRANTED,"exact direct retry");
        check(p.start(launch,7)>0,"direct permission used twice");
        for (Policy.Request changed:List.of(direct(SOURCE,WX,VIEW),
                new Policy.Request(SOURCE,WX,MAIN,null,WX+"/.Other",null,Set.of(LAUNCHER)),
                new Policy.Request(SOURCE,WX,MAIN,null,WX+"/.Entry",null,Set.of(LAUNCHER),WX,null),
                new Policy.Request(SOURCE,WX,MAIN,null,WX+"/.Entry",null,Set.of(LAUNCHER),null,"different"))) {
            p=policy(new Rules(),SOURCE);
            id=p.start(launch,1);
            check(p.answer(id,true,2) && p.start(changed,3)>0,"changed direct request consumed grant");
        }
        Rules block=new Rules(); block.mode=Rules.BLOCK;
        p=policy(block,SOURCE);
        check(p.start(link,10)==Policy.DENY && p.start(opaque,20)==Policy.DENY,"block without a prompt");
    }

    private static void notificationShade() throws Exception {
        ShadeState.Filter filter=new ShadeState.Filter(10777,2040,1|2|4|8|65536);
        check(filter.matches(0,10777,2040,256),"valid default display shade");
        check(!filter.matches(1,10777,2040,0),"other display");
        check(!filter.matches(0,10001,2040,0),"untrusted owner");
        check(!filter.matches(0,10777,2000,0),"collapsed status bar");
        for (int mask=1;mask<16;mask++) check(!filter.matches(0,10777,2040,mask),"excluded window flags");
        check(!filter.matches(0,10777,2040,65536),"cloned window");
        Rules block=new Rules(); block.put(SOURCE,Rules.ALL,Rules.BLOCK);
        ShadeState shade=new ShadeState();
        Policy p=new Policy(Set.of(),HOME,block,shade);
        p.foreground(SOURCE);
        Policy.Request link=link(SOURCE,WX), launch=direct(SOURCE,WX,MAIN);
        check(!shade.available() && p.start(link,0)==Policy.DENY,"no observer");
        shade.interactive(true);
        shade.update(false,1);
        check(shade.available() && p.start(link,2)==Policy.DENY,"collapsed shade at startup");
        shade.update(true,10);
        check(p.start(link,20)==Policy.FROM_SHADE,"notification over blocked foreground");
        shade.update(true,21);
        check(p.start(link,22)==Policy.DENY,"repeated window update rearmed shade");
        shade.update(false,23);
        check(p.start(link,24)==Policy.DENY,"second pass after collapse");
        shade.update(true,30);
        shade.update(false,40);
        shade.update(false,41);
        check(p.start(launch,40+ShadeState.COLLAPSE_MS-1)==Policy.FROM_SHADE,"launch after collapse");
        check(p.start(launch,40+ShadeState.COLLAPSE_MS-1)==Policy.DENY,"second direct launch");
        shade.update(true,500);
        shade.update(false,510);
        shade.update(false,520);
        check(p.start(link,510+ShadeState.COLLAPSE_MS)==Policy.DENY,"old shade state leaked");
        shade.update(true,1000);
        shade.interactive(false);
        shade.interactive(true);
        shade.update(false,1001);
        check(p.start(link,1002)==Policy.DENY,"lock leaked a pass");
        shade.update(true,1100);
        p.foreground(HOME);
        p.foreground(SOURCE);
        check(p.start(link,1101)==Policy.DENY,"foreground change leaked a pass");
        shade.update(false,1150);
        shade.update(true,1200);
        check(p.start(direct(SOURCE,SOURCE,MAIN),1201)==Policy.PASS,"same app notification");
        check(p.start(link,1202)==Policy.DENY,"same app notification left a pass");
        shade.reset();
        check(!shade.available() && p.start(link,1203)==Policy.DENY,"observer detached");
        shade.update(true,1300);
        ExecutorService pool=Executors.newFixedThreadPool(8);
        CountDownLatch go=new CountDownLatch(1);
        AtomicInteger passed=new AtomicInteger(),denied=new AtomicInteger();
        for (int n=0;n<80;n++) pool.submit(()->{
            go.await();
            int result=p.start(launch,1301);
            if (result==Policy.FROM_SHADE) passed.incrementAndGet();
            if (result==Policy.DENY) denied.incrementAndGet();
            return null;
        });
        go.countDown();
        pool.shutdown();
        check(pool.awaitTermination(4,TimeUnit.SECONDS) && passed.get()==1 && denied.get()==79,
                "notification must bypass one launch only");
    }
    public static void main(String[] args) throws Exception {
        sequences();
        scope();
        timingAndPermits();
        notificationShade();
        System.out.println("PASS "+count+" cross-app and notification checks, one shade pass in 80 attempts");
    }
}

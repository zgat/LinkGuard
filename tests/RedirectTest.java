// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import static guard.ShadeState.Surface.*;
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
    private static final int SYSTEM_UI=10777, APP_UID=10321, SHADE=2040, SUB_PANEL_TYPE=2017;
    private static final int NON_FOCUS=4, BANNER_FLAGS=8|32;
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

    private static void windows() {
        ShadeState.Filter filter=new ShadeState.Filter(SYSTEM_UI,SHADE,SUB_PANEL_TYPE,1|2|8|65536,NON_FOCUS,BANNER_FLAGS);
        check(filter.match(0,SYSTEM_UI,SHADE,256,0)==PANEL,"valid default display shade");
        check(filter.match(0,SYSTEM_UI,SHADE,NON_FOCUS,BANNER_FLAGS|128)==BANNER,"heads-up over full screen");
        check(filter.match(0,SYSTEM_UI,SUB_PANEL_TYPE,NON_FOCUS,BANNER_FLAGS)==AUXILIARY,"secondary panel signal");
        check(filter.overlay(0,SYSTEM_UI,NON_FOCUS),"trusted compact overlay");
        check(!filter.overlay(0,SYSTEM_UI,0) && !filter.overlay(1,SYSTEM_UI,NON_FOCUS)
                && !filter.overlay(0,APP_UID,NON_FOCUS),"wrong overlay owner, focus or display");
        for (int excluded:new int[]{1,2,8,65536})
            check(!filter.overlay(0,SYSTEM_UI,NON_FOCUS|excluded),"excluded overlay");
        check(ShadeState.Filter.compact(2400,1080,730,35,1670,189),"compact landscape banner");
        check(ShadeState.Filter.compact(1080,2400,82,109,998,302),"compact portrait banner");
        for (int[] rect:new int[][]{{0,0,2400,96},{10,50,210,130},{610,950,1790,1079},
                {1100,60,2390,180},{480,30,1920,560},{-10,30,2270,210},{700,4,1700,5}}) {
            check(!ShadeState.Filter.compact(2400,1080,rect[0],rect[1],rect[2],rect[3]),
                    "bar, side, bottom or oversized window treated as a compact banner");
        }
        for (int layout:new int[]{0,8,32}) {
            check(filter.match(0,SYSTEM_UI,SHADE,NON_FOCUS,layout)==NONE,"non-focusable alone");
            check(filter.match(0,SYSTEM_UI,SUB_PANEL_TYPE,NON_FOCUS,layout)==NONE,"unrelated panel");
        }
        for (int focus:new int[]{0,NON_FOCUS}) {
            check(filter.match(1,SYSTEM_UI,SHADE,focus,BANNER_FLAGS)==NONE,"other display");
            check(filter.match(0,APP_UID,SHADE,focus,BANNER_FLAGS)==NONE,"untrusted owner");
            for (int type:new int[]{2000,2003,2005,2011,2038,2041})
                check(filter.match(0,SYSTEM_UI,type,focus,BANNER_FLAGS)==NONE,"unrelated system window");
            for (int mask=1;mask<16;mask++) {
                if (mask!=NON_FOCUS) check(filter.match(0,SYSTEM_UI,SHADE,mask|focus,BANNER_FLAGS)==NONE,
                        "excluded window flags");
            }
            check(filter.match(0,SYSTEM_UI,SHADE,65536|focus,BANNER_FLAGS)==NONE,"cloned window");
        }
    }
    private static void notificationShade() throws Exception {
        Rules block=new Rules(); block.put(SOURCE,Rules.ALL,Rules.BLOCK);
        ShadeState shade=new ShadeState();
        Policy p=new Policy(Set.of(),HOME,block,shade);
        p.foreground(SOURCE);
        Policy.Request link=link(SOURCE,WX), launch=direct(SOURCE,WX,MAIN);
        check(!shade.available() && p.start(link,0)==Policy.DENY,"no observer");
        shade.interactive(true);
        shade.update(NONE,SYSTEM_UI,1);
        check(shade.available() && p.start(link,2)==Policy.DENY,"collapsed shade at startup");
        shade.update(PANEL,SYSTEM_UI,10);
        check(p.start(link,20)==Policy.FROM_SHADE,"notification over blocked foreground");
        shade.update(PANEL,SYSTEM_UI,21);
        check(p.start(link,22)==Policy.DENY,"repeated window update rearmed shade");
        shade.update(NONE,SYSTEM_UI,23);
        check(p.start(link,24)==Policy.DENY,"second pass after collapse");
        shade.update(PANEL,SYSTEM_UI,30);
        shade.update(NONE,SYSTEM_UI,40);
        shade.update(NONE,SYSTEM_UI,41);
        check(p.start(launch,40+ShadeState.COLLAPSE_MS-1)==Policy.FROM_SHADE,"launch after collapse");
        check(p.start(launch,40+ShadeState.COLLAPSE_MS-1)==Policy.DENY,"second direct launch");
        shade.update(PANEL,SYSTEM_UI,500);
        shade.update(NONE,SYSTEM_UI,510);
        shade.update(NONE,SYSTEM_UI,520);
        check(p.start(link,510+ShadeState.COLLAPSE_MS)==Policy.DENY,"old shade state leaked");
        shade.update(PANEL,SYSTEM_UI,1000);
        shade.interactive(false);
        shade.interactive(true);
        shade.update(NONE,SYSTEM_UI,1001);
        check(p.start(link,1002)==Policy.DENY,"lock leaked a pass");
        shade.update(PANEL,SYSTEM_UI,1100);
        p.foreground(HOME);
        p.foreground(SOURCE);
        check(p.start(link,1101)==Policy.DENY,"foreground change leaked a pass");
        shade.update(NONE,SYSTEM_UI,1150);
        shade.update(PANEL,SYSTEM_UI,1200);
        check(p.start(direct(SOURCE,SOURCE,MAIN),1201)==Policy.PASS,"same app notification");
        check(p.start(link,1202)==Policy.DENY,"same app notification left a pass");
        shade.reset();
        check(!shade.available() && p.start(link,1203)==Policy.DENY,"observer detached");
        shade.update(PANEL,SYSTEM_UI,1300);
        race(p,launch,1301,-1,Policy.FROM_SHADE);
    }
    private static void race(Policy p,Policy.Request launch,long now,int uid,int expected) throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(8);
        CountDownLatch go=new CountDownLatch(1);
        AtomicInteger passed=new AtomicInteger(),denied=new AtomicInteger();
        for (int n=0;n<80;n++) pool.submit(()->{
            go.await();
            int result=p.start(launch,now,uid);
            if (result==expected) passed.incrementAndGet();
            if (result==Policy.DENY) denied.incrementAndGet();
            return null;
        });
        go.countDown();
        pool.shutdown();
        check(pool.awaitTermination(4,TimeUnit.SECONDS) && passed.get()==1 && denied.get()==79,
                "notification must bypass one launch only");
    }
    private static void banners() throws Exception {
        Policy.Request launch=direct(SOURCE,WX,null), link=link(SOURCE,WX);
        for (int mode:new int[]{Rules.ASK,Rules.BLOCK}) {
            Rules rules=new Rules();
            rules.put(SOURCE,Rules.ALL,mode);
            for (boolean retryEnabled:new boolean[]{true,false}) {
                for (Policy.Request r:List.of(launch,link,direct(SOURCE,WX,MAIN),direct(SOURCE,Rules.JD,VIEW))) {
                    ShadeState state=new ShadeState();
                    Policy p=new Policy(Set.of(),HOME,rules,state,retryEnabled,true);
                    p.foreground(SOURCE);
                    state.interactive(true);
                    state.update(BANNER,SYSTEM_UI,10);
                    check(p.start(r,11,SYSTEM_UI)==Policy.FROM_BANNER,"full-screen notification inherited rule");
                    state.update(BANNER,SYSTEM_UI,12);
                    int next=p.start(r,13,SYSTEM_UI);
                    check(mode==Rules.ASK ? next>0 : next==Policy.DENY,"banner pass reused");
                }
            }
        }
        Rules block=new Rules();
        block.put(SOURCE,Rules.ALL,Rules.BLOCK);
        ShadeState state=new ShadeState();
        Policy p=new Policy(Set.of(),HOME,block,state);
        p.foreground(SOURCE);
        state.interactive(true);
        check(p.start(link,0,SYSTEM_UI)==Policy.DENY,"work attribution without a window");
        state.update(BANNER,SYSTEM_UI,10);
        check(p.start(launch,9,SYSTEM_UI)==Policy.DENY,"launch predates the banner snapshot");
        check(p.start(link,11,APP_UID)==Policy.DENY,"Bilibili stole a banner pass");
        check(p.start(launch,12)==Policy.DENY,"fallback launch escaped after rejection");
        check(p.start(launch,13,SYSTEM_UI)==Policy.FROM_BANNER,"actual notification lost after app retry");
        state.update(PANEL,SYSTEM_UI,14);
        check(p.start(link,15)==Policy.DENY,"focus change created a second pass");
        state.update(NONE,SYSTEM_UI,16);
        state.update(AUXILIARY,SYSTEM_UI,5000);
        check(p.start(launch,5001)==Policy.DENY,"sub-panel accepted without attribution");
        check(p.start(launch,5002,APP_UID)==Policy.DENY,"sub-panel accepted for an app");
        check(p.start(launch,5003,SYSTEM_UI)==Policy.FROM_BANNER,"corroborated system sub-panel");
        state.update(NONE,SYSTEM_UI,5004);
        state.update(BANNER,SYSTEM_UI,9000);
        state.update(NONE,SYSTEM_UI,9001);
        state.update(NONE,SYSTEM_UI,9010);
        check(p.start(launch,9001+ShadeState.COLLAPSE_MS-1)==Policy.FROM_BANNER,"launch just after banner closed");
        state.update(BANNER,SYSTEM_UI,10000);
        state.update(NONE,SYSTEM_UI,10001);
        state.update(NONE,SYSTEM_UI,10100);
        check(p.start(link,10001+ShadeState.COLLAPSE_MS,SYSTEM_UI)==Policy.DENY,"stale closed banner");
        state.update(BANNER,SYSTEM_UI,15000);
        state.update(BANNER,SYSTEM_UI,24500);
        check(p.start(launch,15000+ShadeState.BANNER_FALLBACK_MS)==Policy.DENY,"stuck banner renewed");
        state.update(NONE,SYSTEM_UI,26000);
        state.update(BANNER,SYSTEM_UI,26001);
        state.interactive(false); state.interactive(true);
        check(p.start(launch,26002,SYSTEM_UI)==Policy.DENY,"screen lock left a banner pass");
        state.update(NONE,SYSTEM_UI,26003);
        state.update(BANNER,SYSTEM_UI,26004);
        p.foreground(HOME); p.foreground(SOURCE);
        check(p.start(launch,26005,SYSTEM_UI)==Policy.DENY,"foreground switch left a banner pass");
        state.update(NONE,SYSTEM_UI,26006);
        state.update(BANNER,SYSTEM_UI,26007);
        check(p.start(direct(SOURCE,SOURCE,null),26008,SYSTEM_UI)==Policy.PASS,"same app banner");
        check(p.start(launch,26009,SYSTEM_UI)==Policy.DENY,"same app left a pass");
        state.update(NONE,SYSTEM_UI,26010);
        Policy disabled=new Policy(Set.of(),HOME,block,state,true,false);
        disabled.foreground(SOURCE);
        state.update(BANNER,SYSTEM_UI,26011);
        check(disabled.start(launch,26012,SYSTEM_UI)==Policy.DENY,"banner setting ignored");
        state.update(NONE,SYSTEM_UI,26013);
        check(disabled.start(launch,26014,SYSTEM_UI)==Policy.DENY,"banner disabled after collapse");
        state.update(PANEL,SYSTEM_UI,26015);
        check(disabled.start(launch,26016,SYSTEM_UI)==Policy.FROM_SHADE,"banner toggle disabled shade");
        state.update(NONE,SYSTEM_UI,26017);
        Policy ask=new Policy(Set.of(),HOME,new Rules(),state);
        ask.foreground(SOURCE);
        int id=ask.start(link,26018);
        state.update(BANNER,SYSTEM_UI,26019);
        check(id>0 && ask.start(launch,26020)==Policy.DENY && ask.waiting(id,26021),"unverified retry while asking");
        check(ask.answer(id,false,26022) && ask.start(launch,26023)==Policy.DENY,"Keep blocking lost to banner");
        check(ask.start(launch,26024,SYSTEM_UI)==Policy.FROM_BANNER,"notification after Keep blocking");
        state.update(NONE,SYSTEM_UI,26025);
        id=ask.start(link,26026,APP_UID);
        state.update(BANNER,SYSTEM_UI,26027);
        check(id>0 && ask.start(launch,26028,SYSTEM_UI)==Policy.FROM_BANNER,"banner behind queued prompt");
        check(!ask.waiting(id,26029) && !ask.answer(id,true,26030),"queued prompt survived notification");
        state.update(NONE,SYSTEM_UI,26031);
        state.update(BANNER,SYSTEM_UI,30000);
        race(p,launch,30001,SYSTEM_UI,Policy.FROM_BANNER);
    }
    public static void main(String[] args) throws Exception {
        sequences();
        scope();
        timingAndPermits();
        windows();
        notificationShade();
        banners();
        System.out.println("PASS "+count+" cross-app and notification checks, one pass each for 80 shade and 80 banner attempts");
    }
}

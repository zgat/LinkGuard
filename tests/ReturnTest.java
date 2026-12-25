// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Synthetic app pairs and elapsed times only. No sign-in data is needed. */
public final class ReturnTest {
    private static final String A="org.example.client", B="org.example.provider", C="org.example.third";
    private static final int B_UID=10200, OTHER_UID=10300;
    private static final long START=9700, END=START+120000;
    private static int checks;

    private static void check(boolean ok,String why) {
        if (!ok) throw new AssertionError(why);
        checks++;
    }
    private static Policy policy(Rules rules,boolean retry,ShadeState shade) {
        Policy p=new Policy(Set.of(),"org.example.home",rules,shade,retry,true,true);
        p.foreground(A);
        return p;
    }
    private static Policy policy() { return policy(new Rules(),true,new ShadeState()); }
    private static Policy.Request request(String from,String to,String data) {
        return new Policy.Request(from,to,data==null?null:Replay.VIEW,data,to+"/.Entry",null,null);
    }
    private static Policy.Request back() { return request(B,A,"example://result/changed"); }
    private static int prompt(Policy p,Policy.Request r) {
        int id=p.start(r,1);
        check(id>0,"outbound prompt");
        p.noteTargetUid(id,B_UID);
        p.noteTargetUid(id+1,OTHER_UID);
        return id;
    }
    private static void launch(Policy p,String mode) {
        Policy.Request original=request(A,B,mode.equals("native")?null:"https://example.org/signin");
        int id=prompt(p,original);
        if (mode.equals("native")) {
            check(!p.canReplay(id,2) && p.answer(id,true,3),"opaque entry");
            check(p.start(request(A,B,null),START)==Policy.GRANTED,"original caller retry");
        } else {
            // With retries disabled the direct delivery window is only two seconds.
            Policy.Request replay=p.allowReplay(id,"test",p.retryEnabled?3:START-500);
            check(replay!=null,"verified link");
            Policy.Request winner=mode.equals("replay")?replay:request(A,B,"https://example.org/other");
            check(p.start(winner,START)==Policy.GRANTED,"public link or changed same-origin retry");
        }
        p.foreground(B);
    }
    private static void roundTrips() {
        for (String mode:List.of("native","replay","domain")) {
            for (boolean retry:new boolean[]{true,false}) {
                if (!retry && !mode.equals("replay")) continue;
                for (int uid:new int[]{-1,B_UID}) {
                    for (Policy.Request callback:List.of(back(),request(B,A,null),
                            new Policy.Request(B,A,Replay.VIEW,"https://other.example/result",A+"/.DeepLink",
                                    null,Set.of(Replay.BROWSABLE),A,"provider-id"))) {
                        Policy p=policy(new Rules(),retry,new ShadeState());
                        launch(p,mode);
                        p.expire(START+Policy.GRANT_MS+100);
                        check(p.start(request(B,B,null),END-2)==Policy.PASS,"internal step");
                        p.foreground(B);
                        check(p.start(callback,END-1,uid)==Policy.PASS,"original callback passes at 119999 ms");
                        check(p.start(back(),END-1,uid)>0,"one return per approval");
                    }
                }
                Policy p=policy(new Rules(),retry,new ShadeState());
                launch(p,mode);
                check(p.start(back(),END,B_UID)>0,"exact 120 second expiry");
            }
        }
    }
    private static void handoffAndReturn() {
        for (boolean retry:new boolean[]{true,false}) {
            Policy p=policy(new Rules(),retry,new ShadeState());
            int id=prompt(p,request(A,B,"https://example.org/signin"));
            Policy.Request replay=p.allowReplay(id,"entry",START-50);
            check(p.start(replay,START)==Policy.GRANTED,"dispatcher allowed");
            p.foreground(B);
            Policy.Request tab=new Policy.Request(B,B,replay.action,replay.uri,B+"/.Tab",null,
                    replay.categories,B,replay.identifier);
            check(p.start(tab,START+20)==Policy.PASS,"internal handoff preserves the return");
            check(p.start(back(),START+40)==Policy.PASS,"immediate callback goes through");
            p.foreground(A);
            check(p.start(request(A,B,null),START+60)>0,"return must not arm a new trip");
        }
        for (int uid:new int[]{-1,OTHER_UID}) {
            Policy p=policy();
            int id=p.start(request(A,B,null),1);
            check(p.answer(id,true,2),"consent without a package lookup");
            check(p.start(request(A,B,null),3)==Policy.GRANTED,"launch without a package lookup");
            p.foreground(B);
            int result=p.start(back(),4,uid);
            check(uid<0?result==Policy.PASS:result>0,"unknown UID must not match positive attribution");
        }
        for (String mode:List.of("native","domain")) {
            Policy p=policy();
            launch(p,mode);
            check(p.start(request(B,A,null),START+1,B_UID)==Policy.PASS,"one native return");
            p.foreground(A);
            check(p.start(request(A,B,null),START+2)>0,"no automatic relaunch after "+mode);
        }
    }
    private static void boundaries() {
        for (String state:List.of("declined","unanswered","unused","unresolved","always","timeout")) {
            Rules rules=new Rules();
            if (state.equals("always")) rules.put(A,B,Rules.ALLOW);
            Policy p=policy(rules,true,new ShadeState());
            int id=p.start(request(A,B,"https://example.org"),1);
            switch (state) {
                case "declined": check(p.answer(id,false,2),"decline"); break;
                case "timeout": check(!p.answer(id,true,1+Policy.QUESTION_MS),"late approval"); break;
                case "unused": check(p.answer(id,true,2),"unused retry"); break;
                case "unresolved": check(p.allowReplay(id,"test",2)!=null,"not delivered"); break;
                case "always": check(id==Policy.PASS,"no explicit approval"); break;
                default: check(id>0,"unanswered");
            }
            p.foreground(B);
            check(p.start(back(),20000)>0,"no return after "+state);
        }
        for (String app:new String[]{null,C,A,"org.example.home"}) {
            Policy p=policy();
            launch(p,"native");
            p.foreground(app);
            p.foreground(B);
            check(p.start(back(),START+1)>0,"leaving the provider cancels the return");
        }
        for (Policy.Request other:List.of(request(B,C,null),request(B,C,"other://unexpected"),
                new Policy.Request(B,A,Replay.VIEW,"app://result",C+"/.Page",null,null),
                new Policy.Request(B,A,Replay.VIEW,"app://result",A+"/.Page",null,null,C,null))) {
            Policy p=policy();
            launch(p,"replay");
            check(p.start(other,START+1)>0,"third party or conflicting destination");
            check(p.start(back(),START+2)==Policy.DENY,"must not bypass a new prompt");
        }
        Policy p=policy();
        launch(p,"native");
        check(p.start(back(),START+2,OTHER_UID)>0,"conflicting attribution");
        p=policy();
        launch(p,"native");
        check(p.start(new Policy.Request(B,A,Replay.VIEW,"app://result",A+"/.Result",null,null,
                A,Replay.PREFIX+"forged"),START+1)==Policy.DENY,"reject stale replay markers");
        check(p.start(back(),START+2)==Policy.PASS,"unrelated invalid marker cannot use the return");
    }
    private static void priority() {
        for (String scope:List.of("pair","source","target","global")) {
            Rules rules=new Rules();
            rules.put(A,B,Rules.ASK);
            if (scope.equals("global")) rules.mode=Rules.BLOCK;
            else rules.put(scope.equals("target")?"*":B,scope.equals("source")?"*":A,Rules.BLOCK);
            Policy p=policy(rules,true,new ShadeState());
            launch(p,"native");
            check(p.start(back(),START+1)==Policy.DENY,"reverse block "+scope);
            check(p.start(request(B,A,null),START+2)==Policy.DENY,"blocked fallback "+scope);
        }
        ShadeState shade=new ShadeState();
        Policy p=policy(new Rules(),true,shade);
        launch(p,"replay");
        shade.interactive(true);
        shade.update(ShadeState.Surface.PANEL,10777,START+1);
        check(p.start(request(B,A,null),START+2)==Policy.FROM_SHADE,"notification attribution");
        check(p.start(back(),START+3)>0,"no extra return after a notification");
    }
    private static void race() throws Exception {
        Policy p=policy();
        launch(p,"replay");
        ExecutorService pool=Executors.newFixedThreadPool(8);
        CountDownLatch go=new CountDownLatch(1);
        AtomicInteger passes=new AtomicInteger(),prompts=new AtomicInteger(),blocks=new AtomicInteger();
        for (int i=0;i<80;i++) pool.submit(()->{
            go.await();
            int result=p.start(back(),START+1,B_UID);
            if (result==Policy.PASS) passes.incrementAndGet();
            if (result>0) prompts.incrementAndGet();
            if (result==Policy.DENY) blocks.incrementAndGet();
            return null;
        });
        go.countDown();
        pool.shutdown();
        check(pool.awaitTermination(5,TimeUnit.SECONDS) && passes.get()==1 && prompts.get()==1
                && blocks.get()==78,"concurrent returns must share a single pass");
    }
    public static void main(String[] args) throws Exception {
        roundTrips();
        handoffAndReturn();
        boundaries();
        priority();
        race();
        System.out.println("PASS "+checks+" return checks, one return across 80 concurrent requests");
    }
}

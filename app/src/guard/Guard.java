// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import android.app.ActivityManager;
import android.app.IActivityController;
import android.app.KeyguardManager;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.Process;
import android.os.ResultReceiver;
import android.os.SystemClock;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Shared enforcement. Only the app UID can apply rules. Never dispatch an intercepted Intent. */
public final class Guard extends IGuard.Stub {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean scheduled = new AtomicBoolean();
    private final AtomicInteger blocked = new AtomicInteger(), approvals = new AtomicInteger();
    private final AtomicInteger directBlocks = new AtomicInteger(), shadePasses = new AtomicInteger();
    private final AtomicInteger bannerPasses = new AtomicInteger(), toolPasses = new AtomicInteger();
    private final ShadeState shade = new ShadeState();
    private AutoCloseable shadeObserver;
    private final Context client;
    private final int appUid;
    private volatile Policy policy;
    private final Runnable expireReturn = () -> {
        Policy p=policy;
        if (p!=null) p.expire(now());
    };
    private Platform os;
    private IBinder manager;
    private boolean observing, registered;
    private volatile boolean terminating;
    private String owner, problem = "OFF", current;
    private final IBinder.DeathRecipient death = () -> handler.post(this::terminate);

    public Guard(Context context) {
        this(context,false);
    }
    Guard(Context context,boolean root) {
        client = context;
        appUid = context.getApplicationInfo().uid;
        if (Process.myUid()!=(root?0:2000) || !Platform.APP.equals(context.getPackageName())
                || appUid < 10000 || appUid >= 100000)
            throw new SecurityException("Unexpected service identity or profile");
    }
    private static long now() { return SystemClock.elapsedRealtime(); }
    private void check() {
        if (Binder.getCallingUid()!=appUid) throw new SecurityException();
    }
    private String call(Callable<String> task) {
        check();
        if (terminating) return "OFF";
        FutureTask<String> future = new FutureTask<>(task);
        handler.post(future);
        try { return future.get(15,TimeUnit.SECONDS); }
        catch (Exception e) {
            handler.post(() -> stop("TIMEOUT"));
            return "TIMEOUT";
        }
    }
    @Override public String apply(String text, IBinder server, boolean retryEnabled, boolean allowBanners,
                                  boolean sameDomain) {
        check();
        Rules next = Rules.parse(text);
        return call(() -> {
            String phase = "FRAMEWORK";
            try {
                if (terminating || server==null || !server.pingBinder()) return "OFF";
                if (manager==null) {
                    server.linkToDeath(death,0);
                    manager=server;
                } else if (!manager.equals(server)) {
                    stop("SERVER");
                    return problem;
                }
                if (os==null) os=new Platform(client);
                phase="CHECK";
                String present=Platform.controller();
                if (owner!=null && !owner.equals(present)) { stop("LOST"); return problem; }
                if (owner==null && !"none".equals(present)) return problem="BUSY";
                if (owner!=null && text.equals(current) && policy!=null
                        && policy.retryEnabled==retryEnabled && policy.allowBanners==allowBanners
                        && policy.sameDomain==sameDomain) return counts();
                phase="TASK_OBSERVER";
                if (!observing) { os.observe(tasks,true); observing=true; }
                phase="SCREEN_EVENTS";
                if (!registered) {
                    IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);
                    f.addAction(Intent.ACTION_SCREEN_ON);
                    f.addAction(Intent.ACTION_USER_PRESENT);
                    os.context.registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED);
                    registered=true;
                }
                phase="SYSTEM_LIST";
                Policy nextPolicy = new Policy(os.systemApps(),os.home,next,shade,retryEnabled,allowBanners,sameDomain);
                phase="TOP";
                String front = os.front();
                // The grant panel can briefly leave the active task without a top
                // activity. Wait only during setup, before registering a controller.
                if (front==null && owner==null && interactive()) {
                    for (int step=0;step<4 && front==null && interactive();step++) {
                        SystemClock.sleep(150);
                        front=os.front();
                    }
                }
                boolean awake=interactive();
                if (awake && front==null) throw new IllegalStateException();
                nextPolicy.foreground(awake ? front : null);
                shade.interactive(awake);
                if (shadeObserver==null) {
                    try { shadeObserver=ShadeObserver.listen(os.context,shade); }
                    catch (Exception | LinkageError unsupported) { shade.reset(); }
                }
                if (owner==null) {
                    phase="REGISTER";
                    if (!"none".equals(Platform.controller())) { stop("BUSY"); return problem; }
                    os.setController(controller);
                    phase="VERIFY";
                    String installed=Platform.controller();
                    if (!installed.matches("android\\.app\\.IActivityController\\$Stub\\$Proxy@[0-9a-fA-F]+"))
                        throw new IllegalStateException();
                    owner=installed;
                }
                current=text;
                problem="OFF";
                policy=nextPolicy;
                schedule();
                return counts();
            } catch (Throwable t) {
                Throwable err=t instanceof java.lang.reflect.InvocationTargetException && t.getCause()!=null?t.getCause():t;
                stop(phase+"_"+err.getClass().getSimpleName());
                if ("VERIFY".equals(phase)) handler.postDelayed(this::terminate,500);
                return problem;
            }
        });
    }
    private String counts() {
        return "ON "+blocked.get()+" "+approvals.get()+" "+directBlocks.get()+" "
                +(shade.available()?shadePasses.get()+" "+bannerPasses.get()+" "+toolPasses.get():"-");
    }
    @Override public String status() {
        return call(() -> {
            if (owner==null || policy==null) return problem;
            try {
                if (!owner.equals(Platform.controller())) { stop("LOST"); return problem; }
                return counts();
            } catch(Exception unavailable) { return "CHECK"; }
        });
    }
    @Override public String pause() {
        return call(() -> { stop("OFF"); return problem; });
    }
    @Override public void destroy() {
        int uid=Binder.getCallingUid();
        if (uid==Process.myUid() || uid==appUid) handler.post(this::terminate);
    }
    void release() {
        terminating=true;
        stop("OFF");
    }
    private void terminate() {
        release();
        System.exit(0);
    }
    private void stop(String why) {
        policy=null;
        handler.removeCallbacks(expireReturn);
        current=null;
        problem=why;
        if (owner!=null) {
            try {
                if (owner.equals(Platform.controller())) {
                    os.setController(null);
                    if (owner.equals(Platform.controller())) problem="RELEASE";
                }
            } catch(Exception e) { problem="RELEASE"; }
            if (!"RELEASE".equals(problem)) owner=null;
        }
        if (observing) try { os.observe(tasks,false); } catch(Exception ignored) {}
        if (registered) try { os.context.unregisterReceiver(screen); } catch(Exception ignored) {}
        if (shadeObserver!=null) try { shadeObserver.close(); } catch(Exception | LinkageError ignored) {}
        shadeObserver=null;
        shade.reset();
        registered=observing=false;
    }
    // Android can call while holding the activity manager lock. Make no outbound
    // Binder calls and do not wait for the confirmation activity on this path.
    private final IActivityController.Stub controller=new IActivityController.Stub() {
        @Override public boolean activityStarting(Intent i,String dest) {
            try {
                Policy p=policy;
                // Our own confirmation has no URI. Never let a rule block its UI.
                if (p!=null && i!=null && !(Platform.APP.equals(dest) && i.getData()==null)) {
                    String from;
                    int choice;
                    long time;
                    synchronized (p) {
                        time=now();
                        from=p.front();
                        Policy.Request r=new Policy.Request(from,dest,i.getAction(),i.getDataString(),
                                i.getComponent()==null ? "" : i.getComponent().flattenToString(),
                                i.getType(),i.getCategories(),i.getPackage(),i.getIdentifier());
                        // These are local Binder thread values. Only accept an attribution
                        // hint from system_server, never an identity in the launching Intent.
                        int workUid=Binder.getCallingUid()==Process.SYSTEM_UID ? Binder.getCallingWorkSourceUid() : -1;
                        choice=p.start(r,time,workUid>=Process.FIRST_APPLICATION_UID ? workUid : -1);
                    }
                    if (choice==Policy.GRANTED) {
                        approvals.incrementAndGet();
                        handler.postDelayed(() -> p.expire(now()),Policy.DUPLICATE_MS+30);
                        handler.removeCallbacks(expireReturn);
                        handler.postDelayed(expireReturn,Policy.RETURN_MS+30);
                    }
                    else if (choice==Policy.FROM_SHADE) shadePasses.incrementAndGet();
                    else if (choice==Policy.FROM_BANNER) bannerPasses.incrementAndGet();
                    else if (choice==Policy.FROM_TOOL) toolPasses.incrementAndGet();
                    else if (choice!=Policy.PASS) {
                        blocked.incrementAndGet();
                        if (i.getData()==null) directBlocks.incrementAndGet();
                        if (choice>0) handler.post(() -> ask(p,choice,from,dest,time));
                        return false;
                    }
                }
                schedule();
            } catch (RuntimeException ignored) { /* malformed input is not a reason to break launches */ }
            return true;
        }
        @Override public boolean activityResuming(String pkg) { schedule(); return true; }
        @Override public boolean appCrashed(String p,int pid,String a,String b,long t,String trace) { return true; }
        @Override public int appEarlyNotResponding(String p,int pid,String a) { return 0; }
        @Override public int appNotResponding(String p,int pid,String a) { return 0; }
        @Override public int systemNotResponding(String message) { return 0; }
    };
    private final TaskStackListener tasks=new TaskStackListener() {
        @Override public void onTaskStackChanged() { schedule(); }
        @Override public void onTaskMovedToFront(ActivityManager.RunningTaskInfo i) { schedule(); }
        @Override public void onTaskFocusChanged(int id,boolean focused) { schedule(); }
        @Override public void onTaskRemoved(int id) { schedule(); }
    };
    private final Runnable update=this::refresh;
    private void schedule() {
        if (scheduled.compareAndSet(false,true)) handler.post(() -> {
            scheduled.set(false);
            refresh();
            handler.removeCallbacks(update);
            handler.postDelayed(update,350L);
        });
    }
    private boolean interactive() {
        return os.context.getSystemService(PowerManager.class).isInteractive()
                && !os.context.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private void refresh() {
        Policy p=policy;
        if (p==null) return;
        try {
            boolean awake=interactive();
            shade.interactive(awake);
            String front=awake?os.front():null;
            if (!Platform.CONFIRMING.equals(front)) p.foreground(front);
            p.expire(now());
        } catch (Exception ignored) { shade.interactive(false); p.foreground(null); }
    }
    private final BroadcastReceiver screen=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                shade.interactive(false);
                Policy p=policy;
                if (p!=null) p.foreground(null);
            } else schedule();
        }
    };
    private void ask(Policy p,int id,String from,String dest,long at) {
        if (policy!=p) return;
        refresh();
        if (!p.waiting(id,now())) return;
        // Resolve the destination outside the activity-manager callback. A missing
        // UID cannot authorize a return with an attributed application UID.
        try {
            int uid=os.context.getPackageManager().getApplicationInfo(dest,0).uid;
            p.noteTargetUid(id,uid);
        } catch (Exception unavailable) { /* Foreground-only matching without attribution. */ }
        boolean offerReplay=p.canReplay(id,now());
        AtomicBoolean seen=new AtomicBoolean();
        Binder reply=new Binder() {
            @Override protected boolean onTransact(int code,Parcel data,Parcel out,int flags) {
                if (Binder.getCallingUid()!=appUid || code<1 || code>3) return false;
                data.enforceInterface("local.linkguard.app.Decision");
                seen.set(true);
                if (code==3) return true;
                ResultReceiver receiver = code==2 && offerReplay && data.dataAvail()>0
                        ? data.readTypedObject(ResultReceiver.CREATOR) : null;
                handler.post(() -> answer(p,id,code==2,receiver));
                return true;
            }
        };
        try {
            os.confirm(from,dest,reply,at+Policy.QUESTION_MS,offerReplay,p.retryEnabled);
            handler.postDelayed(() -> {
                if (policy==p && !seen.get() && p.waiting(id,now())) stop("PROMPT");
            },5000);
            handler.postDelayed(() -> p.expire(now()),Policy.QUESTION_MS+30);
        } catch (Exception denied) { stop("PROMPT"); }
    }
    private void answer(Policy p,int id,boolean allow,ResultReceiver receiver) {
        if (p==policy) refresh();
        if (receiver==null) {
            if (p!=policy || !p.answer(id,allow,now())) return;
            if (!allow) return;
        } else {
            // Only return a verified link after approval. Never forward the incoming
            // Intent or use the privileged user service to open an external app.
            Policy.Request r=p==policy ? p.allowReplay(id,UUID.randomUUID().toString(),now()) : null;
            if (r==null) { receiver.send(0,null); return; }
            Bundle result=new Bundle();
            result.putString("uri",r.uri);
            result.putString("component",r.component);
            result.putString("identifier",r.identifier);
            receiver.send(1,result);
        }
        handler.postDelayed(() -> p.expire(now()),p.approvalMs()+30);
    }
}

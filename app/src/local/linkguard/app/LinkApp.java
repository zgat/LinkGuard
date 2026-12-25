// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import com.hamondev.shevery.api.SheveryApiConstants;
import com.hamondev.shevery.api.SheveryPrivilege;
import guard.IGuard;
import guard.Rules;
import rikka.shizuku.ShizukuProvider;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class LinkApp extends Application {
    private SharedPreferences store;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private SheveryPrivilege.UserServiceArgs args;
    private IGuard remote;
    private final IBinder rootOwner=new Binder();
    private RootConnection root;
    private boolean binding, switching;
    private int generation;
    private static final int REQUEST=27;
    Rules rules;
    boolean desired, busy, rootMode;
    boolean retryEnabled=true, allowBanners=true, sameDomain=true;
    String state="WAIT";
    Runnable refresh;
    void changed() { if(refresh!=null) refresh.run(); }
    boolean running() { return state.startsWith("ON "); }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        // No automatic selection of a root-backed manager during provider startup.
        if (Process.myUid()>=10000) ShizukuProvider.disableAutomaticSuiInitialization();
    }
    @Override public void onCreate() {
        super.onCreate();
        if(Process.myUid()<10000) return;
        store=getSharedPreferences("settings",MODE_PRIVATE);
        retryEnabled=store.getBoolean("retryEnabled",true);
        allowBanners=store.getBoolean("allowBanners",true);
        sameDomain=store.getBoolean("sameDomain",true);
        try {
            rules=Rules.parse(store.getString("rules","G,1"));
            rootMode=store.getBoolean("rootMode",false);
            desired=!rootMode && store.getBoolean("enabled",false);
            if (rootMode) state="OFF";
        } catch(IllegalArgumentException broken) { rules=new Rules(); desired=false; }
        args=new SheveryPrivilege.UserServiceArgs(new ComponentName(this,"guard.Guard"))
                .daemon(true).debuggable(false).version(12).processNameSuffix("linkguard").tag("linkguard");
        // Both providers feed the same Shizuku v13 UserService protocol in the pinned API.
        SheveryPrivilege.addBinderDeadListener(() -> { if (!rootMode) disconnected("WAIT"); });
        SheveryPrivilege.addBinderReceivedListenerSticky(() -> { if (!rootMode) connect(false); });
        SheveryPrivilege.addPermissionResultListener((code,result) -> {
            if(!rootMode && code==REQUEST) {
                state=result==PackageManager.PERMISSION_GRANTED?"OFF":"AUTH";
                connect(false);
            }
        });
        // A slow lookup must not queue service setup behind it when Shizuku pushes first.
        if(!rootMode) new Thread(() -> {
            try { SheveryPrivilege.connectFast(this); } catch (RuntimeException ignored) {}
        },"LinkGuard-discovery").start();
    }
    private final ServiceConnection connection=new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName c, IBinder b) {
            if(rootMode || !desired) return;
            binding=false;
            if(b==null || !b.pingBinder()) { disconnected("BIND"); return; }
            if(remote!=null && remote.asBinder().equals(b) && busy) return;
            remote=IGuard.Stub.asInterface(b);
            sync(false);
        }
        @Override public void onServiceDisconnected(ComponentName c) {
            if(!rootMode) disconnected(desired ? "BIND" : "OFF");
        }
    };
    private void disconnected(String error) {
        ++generation; busy=false; binding=false; switching=false; remote=null; state=error;
        if(root!=null) { root.close(); root=null; }
        if(rootMode) desired=false;
        changed();
    }
    private String check() {
        try {
            if(!SheveryPrivilege.pingBinder()) return "WAIT";
            int uid=SheveryPrivilege.getUid();
            if(uid==0) return "UID";
            if(!SheveryPrivilege.isGranted()) return "AUTH";
            if(uid!=2000) return "UID";
            if(SheveryPrivilege.getVersion()<13) return "API";
            if(!SheveryPrivilege.hasCapability(SheveryApiConstants.CAP_USER_SERVICE)) return "CAP";
            return "OK";
        } catch (RuntimeException e) { return "WAIT"; }
    }
    void authorize() {
        if(busy || rootMode) return;
        try {
            if(!SheveryPrivilege.pingBinder()) SheveryPrivilege.connectFast(this);
            if("AUTH".equals(check())) SheveryPrivilege.requestPermission(REQUEST);
            else connect(true);
        } catch (RuntimeException e) { state="AUTH"; changed(); }
    }
    void connect(boolean manual) {
        if(busy || binding) return;
        if(rootMode) {
            // Refresh, app startup and rule edits must never initiate a su request.
            if(remote!=null && remote.asBinder().pingBinder()) sync(true);
            else if(root!=null) disconnected("ROOT_LOST");
            return;
        }
        if(manual && !SheveryPrivilege.pingBinder()) {
            try { SheveryPrivilege.connectFast(this); } catch (RuntimeException ignored) {}
        }
        String permission=check();
        if(!permission.equals("OK")) { state=permission; changed(); return; }
        if(remote!=null && remote.asBinder().pingBinder()) {
            if(desired || manual) sync(true);
            return;
        }
        if(!desired) { state="OFF"; changed(); return; }
        busy=binding=true;
        state="START";
        int g=++generation;
        changed();
        try {
            SheveryPrivilege.bindUserService(args,connection);
            main.postDelayed(() -> { if(g==generation && binding) disconnected("BIND"); },12000);
        } catch (RuntimeException e) { disconnected("BIND"); }
    }
    void selectRoot(boolean enabled) {
        if (busy || rootMode==enabled) return;
        if (desired || remote!=null) {
            switching=true;
            enable(false);
        } else setMode(enabled);
    }
    private void setMode(boolean enabled) {
        rootMode=enabled;
        store.edit().putBoolean("rootMode",enabled).putBoolean("enabled",false).apply();
        disconnected("OFF");
        if(!rootMode) connect(false);
    }
    private void paused() {
        boolean change=switching;
        if (!rootMode && "OK".equals(check())) {
            try { SheveryPrivilege.unbindUserService(args,connection,true); }
            catch(RuntimeException e) { disconnected("RELEASE"); return; }
        }
        if(change) setMode(!rootMode);
        else disconnected("OFF");
    }
    private void startRoot() {
        if (root!=null || Process.myUid()>=100000) { disconnected("ROOT_DENIED"); return; }
        busy=true;
        state="START";
        changed();
        root=new RootConnection(this,work,(binder,error) -> {
            if(binder==null) { disconnected(error); return; }
            remote=IGuard.Stub.asInterface(binder);
            sync(false);
        });
        root.request();
    }
    void enable(boolean value) {
        if(busy) return;
        desired=value;
        store.edit().putBoolean("enabled",value && !rootMode).apply();
        if(remote!=null && remote.asBinder().pingBinder()) sync(false);
        else if(value && rootMode) startRoot();
        else if(value) connect(true);
        else paused();
    }
    void save(Rules next) {
        rules=Rules.parse(next.encode());
        store.edit().putString("rules",rules.encode()).apply();
        applySettings();
    }
    void setRetryEnabled(boolean enabled) {
        if (busy || enabled==retryEnabled) return;
        retryEnabled=enabled;
        store.edit().putBoolean("retryEnabled",enabled).apply();
        applySettings();
    }
    void setAllowBanners(boolean enabled) {
        if (busy || enabled==allowBanners) return;
        allowBanners=enabled;
        store.edit().putBoolean("allowBanners",enabled).apply();
        applySettings();
    }
    void setSameDomain(boolean value) {
        if (busy || sameDomain==value) return;
        sameDomain=value;
        store.edit().putBoolean("sameDomain",value).apply();
        applySettings();
    }
    private void applySettings() {
        if(desired && remote!=null) sync(false);
        else if(desired) connect(true);
        else changed();
    }
    private void sync(boolean status) { sync(status, !status); }
    private void sync(boolean status, boolean retryStartup) {
        IGuard target=remote;
        if(target==null) return;
        final boolean on=desired;
        final boolean allowRetry=retryEnabled, banners=allowBanners;
        final boolean matchDomain=sameDomain;
        final String saved=rules.encode();
        final int g=++generation;
        final IBinder server=rootMode?rootOwner:SheveryPrivilege.getBinder();
        busy=true; changed();
        work.execute(() -> {
            String answer;
            try {
                if(!on) answer=target.pause();
                else if(status) answer=target.status();
                else answer=target.apply(saved,server,allowRetry,banners,matchDomain);
            } catch (Exception e) { answer="BIND"; }
            final String result=answer==null?"BIND":answer;
            main.post(() -> {
                if(g!=generation) return;
                if("BIND".equals(result)) { disconnected(rootMode?"ROOT_LOST":"BIND");return; }
                if(on && desired && retryStartup && remote==target &&
                        (result.startsWith("TOP_") || result.startsWith("TASK_OBSERVER_") ||
                        result.startsWith("SCREEN_EVENTS_") || result.startsWith("SYSTEM_LIST_"))) {
                    main.postDelayed(() -> {
                        if(g==generation && desired && remote==target) sync(false,false);
                    },800);
                    return;
                }
                busy=false; state=result;
                if(!on && "OFF".equals(result)) {
                    paused();
                    return;
                }
                if(!on) {
                    // Never switch to another backend without an acknowledged pause.
                    switching=false;
                    desired=true;
                }
                changed();
            });
        });
    }
    String description() {
        if(busy) return getString(R.string.checking_state);
        if(running()) {
            String[] parts=state.split(" ");
            String summary=getString(R.string.session_counts,parts[1],parts[2]);
            if (parts.length<5) return summary;
            String counts=summary+"\n"+getString(R.string.direct_blocks,parts[3]);
            if ("-".equals(parts[4])) return counts+"  ·  "+getString(R.string.shade_unavailable);
            if (parts.length>=7) counts+="  ·  "+getString(R.string.tool_passes,parts[6]);
            counts+="\n"+getString(R.string.shade_passes,parts[4]);
            return parts.length<6 ? counts : counts+"  ·  "+getString(R.string.banner_passes,parts[5]);
        }
        switch(state) {
            case "AUTH":return getString(R.string.authorize_hint);
            case "WAIT":return getString(R.string.wait_hint);
            case "CAP":return getString(R.string.cap_hint);
            case "UID":return getString(R.string.uid_hint);
            case "API":return getString(R.string.version_hint);
            case "ROOT_DENIED":return getString(R.string.root_denied);
            case "ROOT_BIND":return getString(R.string.root_bind);
            case "ROOT_LOST":return getString(R.string.root_lost);
            case "OFF":return desired?getString(R.string.saved):getString(R.string.paused_hint);
            case "BUSY":return getString(R.string.busy);
            case "LOST":return getString(R.string.lost);
            case "PROMPT":return getString(R.string.prompt_error);
            case "RELEASE":return getString(R.string.release_error);
            default:
                if(state.startsWith("TOP_") || state.startsWith("TASK_OBSERVER_"))
                    return getString(R.string.top_error);
                return getString(R.string.unknown_state)+state;
        }
    }
}

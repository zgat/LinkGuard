// SPDX-License-Identifier: GPL-3.0-only
package local.linkguard.app;

import android.app.Application;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import com.hamondev.shevery.api.SheveryApiConstants;
import com.hamondev.shevery.api.SheveryPrivilege;
import guard.IGuard;
import guard.Rules;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class LinkApp extends Application {
    private SharedPreferences store;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService work=Executors.newSingleThreadExecutor();
    private SheveryPrivilege.UserServiceArgs args;
    private IGuard remote;
    private boolean binding;
    private int generation;
    private static final int REQUEST=27;
    Rules rules;
    boolean desired, busy;
    String state="WAIT";
    Runnable refresh;
    void changed() { if(refresh!=null) refresh.run(); }
    boolean running() { return state.startsWith("ON "); }

    @Override public void onCreate() {
        super.onCreate();
        if(Process.myUid()<10000) return;
        store=getSharedPreferences("settings",MODE_PRIVATE);
        try {
            rules=Rules.parse(store.getString("rules","G,1"));
            desired=store.getBoolean("enabled",false);
        } catch(IllegalArgumentException broken) { rules=new Rules(); desired=false; }
        args=new SheveryPrivilege.UserServiceArgs(new ComponentName(this,"guard.Guard"))
                .daemon(true).debuggable(false).version(3).processNameSuffix("linkguard").tag("linkguard");
        SheveryPrivilege.addBinderDeadListener(() -> disconnected("WAIT"));
        SheveryPrivilege.addBinderReceivedListenerSticky(() -> connect(false));
        SheveryPrivilege.addPermissionResultListener((code,result) -> {
            if(code==REQUEST) {
                state=result==PackageManager.PERMISSION_GRANTED?"OFF":"AUTH";
                connect(false);
            }
        });
        if(!SheveryPrivilege.pingBinder()) {
            try { SheveryPrivilege.connectFast(this); } catch (RuntimeException ignored) {}
        }
    }
    private final ServiceConnection connection=new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName c, IBinder b) {
            binding=false;
            if(b==null || !b.pingBinder()) { disconnected("BIND"); return; }
            if(remote!=null && remote.asBinder().equals(b) && busy) return;
            remote=IGuard.Stub.asInterface(b);
            sync(false);
        }
        @Override public void onServiceDisconnected(ComponentName c) {
            disconnected(desired ? "BIND" : "OFF");
        }
    };
    private void disconnected(String error) {
        ++generation; busy=false; binding=false; remote=null; state=error; changed();
    }
    private String check() {
        try {
            if(!SheveryPrivilege.pingBinder()) return "WAIT";
            if(!SheveryPrivilege.isGranted()) return "AUTH";
            if(SheveryPrivilege.getUid()!=2000) return "UID";
            if(!SheveryPrivilege.hasCapability(SheveryApiConstants.CAP_USER_SERVICE)) return "CAP";
            return "OK";
        } catch (RuntimeException e) { return "WAIT"; }
    }
    void authorize() {
        try {
            if(!SheveryPrivilege.pingBinder()) SheveryPrivilege.connectFast(this);
            if("AUTH".equals(check())) SheveryPrivilege.requestPermission(REQUEST);
            else connect(true);
        } catch (RuntimeException e) { state="AUTH"; changed(); }
    }
    void connect(boolean manual) {
        if(busy || binding) return;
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
    void enable(boolean value) {
        if(busy) return;
        desired=value;
        store.edit().putBoolean("enabled",value).apply();
        if(remote!=null && remote.asBinder().pingBinder()) sync(false);
        else if(value) connect(true);
        else {
            try {
                if("OK".equals(check())) SheveryPrivilege.unbindUserService(args,connection,true);
                disconnected("OFF");
            } catch (RuntimeException e) { disconnected("RELEASE"); }
        }
    }
    void save(Rules next) {
        rules=Rules.parse(next.encode());
        store.edit().putString("rules",rules.encode()).apply();
        if(desired && remote!=null) sync(false);
        else if(desired) connect(true);
        else changed();
    }
    private void sync(boolean status) { sync(status, !status); }
    private void sync(boolean status, boolean retryStartup) {
        IGuard target=remote;
        if(target==null) return;
        final boolean on=desired;
        final String saved=rules.encode();
        final int g=++generation;
        final IBinder server=SheveryPrivilege.getBinder();
        busy=true; changed();
        work.execute(() -> {
            String answer;
            try {
                if(!on) answer=target.pause();
                else if(status) answer=target.status();
                else answer=target.apply(saved,server);
            } catch (Exception e) { answer="BIND"; }
            final String result=answer==null?"BIND":answer;
            main.post(() -> {
                if(g!=generation) return;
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
                    try { SheveryPrivilege.unbindUserService(args,connection,true); }
                    catch(RuntimeException e) { state="RELEASE"; }
                    remote=null;
                }
                changed();
            });
        });
    }
    String description() {
        if(busy) return "正在核对系统状态…";
        if(running()) {
            String[] parts=state.split(" ");
            return "本次服务已拦截 "+parts[1]+" 次，放行重试 "+parts[2]+" 次";
        }
        switch(state) {
            case "AUTH":return "通过 Shevery 授权后才能启动检查服务";
            case "WAIT":return "先打开 Shevery，连接 ADB 服务后再重试";
            case "CAP":return "请在 Shevery 授权管理中允许用户服务";
            case "UID":return "当前仅支持 Shevery 的 ADB 模式";
            case "OFF":return desired?"规则已保存，等待重新启用":"已暂停。开启后检查跨应用链接";
            case "BUSY":return "启动检查接口已被其他工具占用";
            case "LOST":return "启动检查接口已被替换，未自动抢回";
            case "PROMPT":return "确认窗口未能打开，已停止拦截";
            case "RELEASE":return "尚未确认启动检查接口已释放，请重试停止";
            default:
                if(state.startsWith("TOP_") || state.startsWith("TASK_OBSERVER_"))
                    return "暂时无法识别前台应用。回到此页后请点重新应用";
                return "服务状态待核对 · "+state;
        }
    }
}

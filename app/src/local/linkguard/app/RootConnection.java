// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import com.topjohnwu.superuser.Shell;
import com.topjohnwu.superuser.ipc.RootService;
import guard.RootGuard;
import java.io.IOException;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/** A single foreground request for a bound service. Never cache a general-purpose root shell. */
final class RootConnection implements ServiceConnection {
    private final Context app;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Executor worker;
    private final BiConsumer<IBinder,String> result;
    private boolean closed, binding, connected;
    private Shell launcher;
    private final Runnable timeout=() -> failed("ROOT_BIND");

    RootConnection(Context app, Executor worker, BiConsumer<IBinder,String> result) {
        this.app=app;
        this.worker=worker;
        this.result=result;
    }
    void request() {
        main.postDelayed(timeout,30000);
        worker.execute(() -> {
            try {
                Shell shell=Shell.Builder.create().setContext(app).setTimeout(20).build("su");
                main.post(() -> bind(shell));
            } catch (RuntimeException denied) { main.post(() -> failed("ROOT_DENIED")); }
        });
    }
    private void bind(Shell shell) {
        launcher=shell;
        if (closed) { closeShell(); return; }
        if (!shell.isRoot()) { failed("ROOT_DENIED"); return; }
        try {
            Intent service=new Intent(app,RootGuard.class);
            binding=true;
            Shell.Task task=RootService.bindOrTask(service,app.getMainExecutor(),this);
            if (task!=null) worker.execute(() -> {
                try { shell.execTask(task); }
                catch (IOException | RuntimeException error) { main.post(() -> failed("ROOT_BIND")); }
            });
        } catch (RuntimeException error) { failed("ROOT_BIND"); }
    }
    @Override public void onServiceConnected(ComponentName name, IBinder service) {
        if (closed) { unbind(); return; }
        if (connected) return;
        if (service==null || !service.pingBinder()) { failed("ROOT_BIND"); return; }
        main.removeCallbacks(timeout);
        closeShell();
        connected=true;
        result.accept(service,null);
    }
    @Override public void onNullBinding(ComponentName name) { failed("ROOT_BIND"); }
    @Override public void onServiceDisconnected(ComponentName name) { failed("ROOT_LOST"); }
    private void failed(String reason) {
        if (closed || (connected && !"ROOT_LOST".equals(reason))) return;
        close();
        result.accept(null,reason);
    }
    private void closeShell() {
        Shell shell=launcher;
        launcher=null;
        if (shell!=null) worker.execute(() -> {
            try { shell.close(); } catch (IOException ignored) {}
        });
    }
    private void unbind() {
        try { RootService.unbind(this); } catch (RuntimeException ignored) {}
    }
    void close() {
        if (closed) return;
        closed=true;
        main.removeCallbacks(timeout);
        closeShell();
        if (binding) unbind();
    }
}

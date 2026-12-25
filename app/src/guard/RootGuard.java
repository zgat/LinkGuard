// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

import android.content.Intent;
import android.os.IBinder;
import com.topjohnwu.superuser.ipc.RootService;

/** Bound only by an explicit user action. No boot receiver or public Android service. */
public final class RootGuard extends RootService {
    private Guard guard;

    @Override public IBinder onBind(Intent intent) {
        if (guard==null) guard=new Guard(this,true);
        return guard;
    }
    @Override public void onDestroy() {
        if (guard!=null) guard.release();
    }
}

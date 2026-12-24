// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package android.app;
import android.content.Intent;

// Compile only. The phone supplies the real platform Binder Stub and wire protocol.
public interface IActivityController {
    boolean activityStarting(Intent intent, String pkg);
    boolean activityResuming(String pkg);
    boolean appCrashed(String process, int pid, String msg, String detail, long time, String stack);
    int appEarlyNotResponding(String process, int pid, String annotation);
    int appNotResponding(String process, int pid, String stats);
    int systemNotResponding(String message);
    abstract class Stub extends android.os.Binder implements IActivityController {}
}

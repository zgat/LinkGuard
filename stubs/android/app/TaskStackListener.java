// SPDX-License-Identifier: GPL-3.0-only
package android.app;

// Compile only. Unused callbacks use the system implementation.
public class TaskStackListener {
    public void onTaskStackChanged() {}
    public void onTaskMovedToFront(ActivityManager.RunningTaskInfo info) {}
    public void onTaskFocusChanged(int id, boolean focused) {}
    public void onTaskRemoved(int id) {}
}

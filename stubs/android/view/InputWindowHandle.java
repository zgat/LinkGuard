// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package android.view;

// Compile only. The shell reads these four fields and retains no window objects.
public final class InputWindowHandle {
    public int displayId, ownerUid, layoutParamsType, inputConfig;
}

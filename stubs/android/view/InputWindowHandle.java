// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package android.view;

// Compile only. The service reads window metadata and retains no window objects.
public final class InputWindowHandle {
    public String name;
    public int displayId, ownerUid, layoutParamsType, inputConfig, layoutParamsFlags;
    public android.graphics.Region touchableRegion;
}

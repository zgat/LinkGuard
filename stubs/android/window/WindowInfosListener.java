// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package android.window;

import android.util.Pair;
import android.view.InputWindowHandle;

// Compile only. Supplied by the Android framework on supported devices.
public abstract class WindowInfosListener {
    public static final class DisplayInfo {
        public int mDisplayId;
        public android.util.Size mLogicalSize;
        public android.graphics.Matrix mTransform;
    }
    public abstract void onWindowInfosChanged(InputWindowHandle[] windows,DisplayInfo[] displays);
    public Pair<InputWindowHandle[],DisplayInfo[]> register() { throw new UnsupportedOperationException(); }
    public void unregister() { throw new UnsupportedOperationException(); }
}

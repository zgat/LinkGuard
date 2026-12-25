// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import com.hamondev.shevery.api.SheveryProvider;

/** Keep the SDK's Binder delivery and caller checks, without pulling during registration. */
public final class PassiveSheveryProvider extends SheveryProvider {
    @Override public boolean onCreate() {
        // The SDK's fallback calls our own authority, which Android is still installing here.
        // LinkApp starts discovery after provider registration and mode selection.
        return true;
    }
}

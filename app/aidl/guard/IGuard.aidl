// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package guard;

interface IGuard {
    void destroy() = 16777114;
    String apply(String rules, IBinder server, boolean retryEnabled, boolean allowBanners,
                 boolean sameDomain) = 1;
    String status() = 2;
    String pause() = 3;
}

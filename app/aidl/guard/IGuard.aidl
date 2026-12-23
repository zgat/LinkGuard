// SPDX-License-Identifier: GPL-3.0-only
package guard;

interface IGuard {
    void destroy() = 16777114;
    String apply(String rules, IBinder server) = 1;
    String status() = 2;
    String pause() = 3;
}

// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package androidx.annotation;

public @interface RestrictTo {
    enum Scope { LIBRARY_GROUP_PREFIX, LIBRARY }
    Scope[] value();
}

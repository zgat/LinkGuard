// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package androidx.annotation;

public @interface IntDef {
    long[] value();
    boolean flag() default false;
}

// SPDX-License-Identifier: GPL-3.0-only
package androidx.annotation;

public @interface RestrictTo {
    enum Scope { LIBRARY_GROUP_PREFIX }
    Scope[] value();
}

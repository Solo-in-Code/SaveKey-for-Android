# SPDX-License-Identifier: AGPL-3.0-or-later
# R8 rules for release builds (the defaults already keep native methods, activities and services).

# Settings are saved by enum constant name (AppSettings): keep the names the same in every version.
-keepclassmembers enum io.github.soloincode.savekey.** { <fields>; }

# Error messages fall back to the exception's class name: keep those readable.
-keepnames class * extends java.lang.Throwable

# Readable stack traces in bug reports (line numbers only; the file name is not kept).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

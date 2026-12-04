# libVLC ships no consumer rules. Its native code looks classes, fields and methods up by name.
-keep class org.videolan.** { *; }
-dontwarn org.videolan.**

# QuickJS and Rive are called from native code.
-keep class com.dokar.quickjs.** { *; }
-keep class app.rive.runtime.** { *; }
-dontwarn org.slf4j.**

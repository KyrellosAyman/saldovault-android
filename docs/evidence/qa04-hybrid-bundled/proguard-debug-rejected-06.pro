# Instrumentation directly exercises project classes; shrink unused dependency code.
-keep class com.saldovault.** { *; }
-keep class androidx.concurrent.futures.SuspendToFutureAdapter { *; }
-dontobfuscate

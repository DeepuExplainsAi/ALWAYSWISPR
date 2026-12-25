# Device test of the shrunk build only: keep what the test itself calls.
-keep class com.deepugupta.wispr.** { *; }
-keep class kotlin.** { *; }
-keep class org.junit.** { *; }
-keep class androidx.test.** { *; }
-dontwarn **

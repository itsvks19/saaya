# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

-keepclassmembers class com.itsvks.saaya.service.terminal.GhosttyBridge {
    *** native*;
}
-keepclassmembers class com.itsvks.saaya.service.ssh.NativeSshBridge {
    *** native*;
}

-keepclasseswithmembers class com.itsvks.saaya.** {
    native <methods>;
}

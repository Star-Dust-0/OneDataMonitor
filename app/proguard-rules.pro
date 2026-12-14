# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

-keep class io.ipinfo.api.** { *; }
-keepattributes SourceFile,LineNumberTable
# Guava's TypeToken reads the generic signature of its anonymous subclasses at
# runtime. R8 full mode (the AGP 8 default) strips Signature attributes, which
# made TypeToken throw "isn't parameterized" inside a static initialiser and
# killed HomeFragment before it drew. The call sites no longer subclass TypeToken,
# and these rules keep the attribute for anything else that reflects on generics.
-keepattributes Signature
-keep class com.google.common.reflect.TypeToken { *; }
-keep,allowobfuscation class * extends com.google.common.reflect.TypeToken

# Gson maps JSON keys to field names, so the models' fields must keep their names.
-keep class com.drnoob.datamonitor.adapters.data.** { *; }

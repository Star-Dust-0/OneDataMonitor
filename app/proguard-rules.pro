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

# androidx.work 2.8.1 opens its Room database through Room.getGeneratedImplementation,
# which resolves the generated class by name at runtime. R8 (full mode, on by default
# with AGP 8+) renamed or removed that generated class, so WorkManager threw a
# StartupException from InitializationProvider while the process started and the app
# never drew a frame. Keep exactly the pieces Room resolves by name: the generated
# WorkManager database implementation and the RoomDatabase subclass chain it extends.
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# androidx.startup builds each Initializer by class name from the manifest metadata.
-keep class * implements androidx.startup.Initializer { *; }

-dontwarn androidx.room.**

# OkHttp probes these JSSE providers by reflection; none of them exist on Android, so R8
# reports them as missing classes and stops the build. They are optional by design.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

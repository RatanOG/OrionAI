# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Preserve Firestore data models and @Keep / @PropertyName annotations
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class com.example.data.** { *; }
-keep class com.example.ai.PlannedScene { *; }
-keep class com.example.ai.PlannedVideoScript { *; }

# Preserve source file and line numbers for readable crash diagnostics
-keepattributes SourceFile,LineNumberTable

# JNI entry points and callbacks
-keep class studio.nigun.audio.NativeEngine { *; }
-keepclasseswithmembernames class * { native <methods>; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class studio.nigun.**$$serializer { *; }
-keepclassmembers class studio.nigun.** { *** Companion; }
-keepclasseswithmembers class studio.nigun.** { kotlinx.serialization.KSerializer serializer(...); }
# MediaPipe uses reflection / protobuf lite
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.protobuf.**
-dontwarn javax.lang.model.**
-dontwarn com.google.auto.value.**

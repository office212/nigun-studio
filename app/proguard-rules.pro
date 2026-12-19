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
# MediaPipe hand tracking. The native library calls back into com.google.mediapipe.framework (Packet,
# PacketCreator, PacketListCallback, MediaPipeException, ProtoUtil$SerializedMessage, TextureReleaseCallback)
# by name, so nothing under com.google.mediapipe may be renamed or removed (kept above). Flogger, which the
# MediaPipe framework logs through, finds its backend reflectively (PlatformProvider -> DefaultPlatform);
# R8 currently keeps that constructor on its own, these rules make sure it stays so.
-keep class com.google.common.flogger.backend.system.DefaultPlatform { <init>(); }
-keep class com.google.common.flogger.backend.system.** { *; }
-dontwarn com.google.common.flogger.**
# protobuf-lite messages are read reflectively by field name.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }

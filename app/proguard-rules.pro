# The on-device runtimes are called from native code over JNI, so their names must survive R8.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class ai.onnxruntime.** { *; }
-keepclassmembers class * implements java.io.Closeable { public void close(); }

# Keep annotations the SDKs read at runtime.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn com.google.mediapipe.**
-dontwarn ai.onnxruntime.**
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn org.slf4j.**

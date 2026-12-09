# kotlinx.serialization: conservar serializadores generados de las escenas declarativas.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.viralstudio.ai.** {
    *** Companion;
}
-keepclasseswithmembers class com.viralstudio.ai.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.viralstudio.ai.**$$serializer { *; }

# LiteRT-LM (IA local): la biblioteca nativa llama a clases Kotlin por JNI y el AAR no trae
# reglas propias. Se conservan para que R8 no las elimine ni renombre en la APK release.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.ai.edge.litert.** { *; }
-keep class com.google.gson.** { *; }
-dontwarn com.google.ai.edge.**

# ONNX Runtime (voz Chatterbox local): clases usadas desde JNI.
-keep class ai.onnxruntime.** { *; }

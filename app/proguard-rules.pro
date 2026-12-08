# kotlinx.serialization: conservar serializadores generados de las escenas declarativas.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.viralstudio.ai.** {
    *** Companion;
}
-keepclasseswithmembers class com.viralstudio.ai.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.viralstudio.ai.**$$serializer { *; }

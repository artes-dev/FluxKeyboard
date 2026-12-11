# Flux Foldable Keyboard ProGuard rules
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.flux.foldakey.model.**$$serializer { *; }
-keepclassmembers class com.flux.foldakey.model.** {
    *** Companion;
}

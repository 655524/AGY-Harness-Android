-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.gmh.app.data.remote.**$$serializer { *; }
-keepclassmembers class com.gmh.app.data.remote.** {
    *** Companion;
}
-keepclasseswithmembers class com.gmh.app.data.remote.** {
    kotlinx.serialization.KSerializer serializer(...);
}

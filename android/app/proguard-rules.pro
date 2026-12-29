# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.zehn.app.data.**$$serializer { *; }
-keepclassmembers class com.zehn.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.zehn.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

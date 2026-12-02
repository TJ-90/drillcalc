# kotlinx.serialization – keep generated serializers for the persisted model
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.drillcalc.core.**$$serializer { *; }
-keepclassmembers class com.drillcalc.core.** { *** Companion; }
-keepclasseswithmembers class com.drillcalc.core.** { kotlinx.serialization.KSerializer serializer(...); }

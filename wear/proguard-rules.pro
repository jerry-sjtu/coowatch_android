# ProGuard / R8 rules for Coowatch Wear OS 6 Companion (:wear)

# Keep kotlinx.serialization runtime and generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.coowatch.**$$serializer { *; }
-keepclassmembers class com.coowatch.** {
    *** Companion;
}
-keepclasseswithmembers class com.coowatch.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep WearableListenerService and Play Services Wearable entry points
-keep class com.coowatch.push.wear.push.WearDataListenerService { *; }
-keep public class * extends com.google.android.gms.wearable.WearableListenerService

# Keep Watch Face Push API classes
-keep class androidx.wear.watchfacepush.** { *; }
-dontwarn androidx.wear.watchfacepush.**

# Preserve line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

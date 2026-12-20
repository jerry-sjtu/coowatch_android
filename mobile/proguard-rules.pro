# ProGuard / R8 rules for Coowatch Mobile (:mobile)

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.coowatch.push.**$$serializer { *; }
-keepclassmembers class com.coowatch.push.** {
    *** Companion;
}
-keepclasseswithmembers class com.coowatch.push.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Google Play Billing Library
-keep class com.android.billingclient.api.** { *; }

# Google Play Services Wearable & Credential Manager
-keep class com.google.android.gms.wearable.** { *; }
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Keep stack trace line numbers for crash triage
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

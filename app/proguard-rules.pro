# R8 / Proguard rules for GrokMausAndroid
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.grokmaus.android.data.**$$serializer { *; }
-keepclassmembers class com.grokmaus.android.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.grokmaus.android.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.grokmaus.android.data.** { *; }

# OkHttp & Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ZXing barcode scanner
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# Coil
-keep class coil.** { *; }
-dontwarn coil.**

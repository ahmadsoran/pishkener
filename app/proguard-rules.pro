# Keep source file & line numbers for readable Play Console crash traces after deobfuscation
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Room Database
-keepclassmembers class * {
    @androidx.room.* <methods>;
    @androidx.room.* <fields>;
}
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.pishkener.app.core.database.entity.** { *; }
-keep class com.pishkener.app.core.database.Converters { *; }

# kotlinx.serialization (official R8 rules)
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.pishkener.app.**$$serializer { *; }
-keepclassmembers class com.pishkener.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.pishkener.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep enums serialized by name (Room TypeConverters, SharedPreferences, kotlinx.serialization)
-keepclassmembers enum com.pishkener.app.** { *; }

# Keep @Serializable data models intact
-keep @kotlinx.serialization.Serializable class com.pishkener.app.** { *; }

# USB Serial Driver (FTDI, CP210x, CH340, PL2303)
-keep class com.hoho.android.usbserial.** { *; }

# OkHttp / Okio optional platform warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

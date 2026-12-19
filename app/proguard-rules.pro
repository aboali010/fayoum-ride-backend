# Fayoum Ride release (R8) keep rules.
# Firestore maps documents to model classes by reflection, so model field
# names must survive minification.
-keep class com.fayoumride.app.data.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes *Annotation*

# kotlinx.serialization generated serializers are looked up reflectively.
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room generated implementations.
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**

# Entry points referenced from the manifest.
-keep class com.fayoumride.app.FayoumRideApplication { *; }
-keep class com.fayoumride.app.MainActivity { *; }
-keep class com.fayoumride.app.data.FayoumMessagingService { *; }
-keep class com.fayoumride.app.data.DriverLocationService { *; }

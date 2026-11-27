# FoodBridge R8 / ProGuard Keep Rules (R8 Full Mode compatible)

# Preserve Kotlin metadata, generic signatures, annotations, and line numbers
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,Exceptions

# Kotlin Coroutines (required for Retrofit suspend function reflection under R8 full mode)
-keep class kotlin.coroutines.Continuation { *; }
-keepclassmembers class * {
    kotlin.coroutines.Continuation *;
}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# Retrofit 2.9+ R8 Full-Mode Rules
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep class retrofit2.Response { *; }
-keep,allowobfuscation,allowshrinking class * extends retrofit2.Response
-keep interface org.foodbridge.app.core.network.FoodBridgeApiService { *; }
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation class kotlin.coroutines.Continuation
-dontwarn retrofit2.**
-dontwarn org.codehaus.mojo.animal_snuff.IgnoreJRERequirement
-dontwarn javax.annotation.**

# Gson R8 Full-Mode Rules
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keep class org.foodbridge.app.data.models.** { *; }
-keep class org.foodbridge.app.core.location.PlaceSuggestion { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Room Persistence
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# OpenStreetMap (OSMDroid)
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**
-dontwarn org.slf4j.**

# CameraX
-keep class androidx.camera.** { *; }

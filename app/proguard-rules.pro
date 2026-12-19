# ReMesh R8 rules: shrink unused code/resources and optimize bytecode without obfuscating
# class names (keeps Gson/MESH DTOs safe and reduces false positives in Play Protect).
-dontobfuscate

# Keep Kotlin metadata and Compose/Retrofit/Gson reflection signatures
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault

# Gson & MESH data models
-keep class ru.mesh.expressive.data.model.** { *; }
-keep class ru.mesh.expressive.data.remote.** { *; }
-keep class ru.mesh.expressive.data.local.** { *; }
-keep class com.google.gson.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Retrofit service interfaces
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep interface ru.mesh.expressive.data.remote.** { *; }

# Keep AndroidX Security Crypto / Tink primitives if referenced reflectively
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# OkHttp / Okio optional platform warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Markwon / JLaTeXMath
-dontwarn io.noties.markwon.**
-dontwarn ru.noties.**
-dontwarn org.scilab.forge.jlatexmath.**

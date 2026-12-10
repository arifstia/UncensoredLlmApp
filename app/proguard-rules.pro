# Llama.kt / llama.cpp native libs
-keep class com.github.litl.llama.** { *; }
-keep class org.ggml.** { *; }

# OkHttp / Okio
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# Kotlinx Serialization
-keep class kotlinx.serialization.** { *; }

# Coil
-keep class coil3.** { *; }

# WorkManager
-keep class androidx.work.** { *; }

# Coroutines
-keep class kotlinx.coroutines.** { *; }

# Prevent obfuscation of native method names
-keepclasseswithmembernames class * {
    native <methods>;
}
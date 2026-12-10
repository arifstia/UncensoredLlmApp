package com.example.uncensoredllm

import android.app.Application
import android.content.Context
import android.util.Log
import com.github.litl.llama.Llama
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class UncensoredLlmApplication : Application() {

    val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var llamaInitialized = false

    override fun onCreate() {
        super.onCreate()
        // Initialize llama.kt native library early
        initLlama()
    }

    private fun initLlama() {
        coroutineScope.launch {
            try {
                // This loads the native libraries (libllama.so, libggml.so, etc.)
                Llama.init()
                llamaInitialized = true
                Log.i("UncensoredLlm", "llama.kt native libraries loaded successfully")
            } catch (e: Exception) {
                Log.e("UncensoredLlm", "Failed to initialize llama.kt", e)
            }
        }
    }

    companion object {
        @JvmStatic
        fun getInstance(context: Context): UncensoredLlmApplication {
            return context.applicationContext as UncensoredLlmApplication
        }
    }
}
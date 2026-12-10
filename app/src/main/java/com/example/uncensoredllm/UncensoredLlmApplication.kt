package com.example.uncensoredllm

import android.app.Application
import android.content.Context
import android.util.Log
import com.suhel.llamabro.LlamaBro

class UncensoredLlmApplication : Application() {

    lateinit var llama: LlamaBro
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        llama = LlamaBro.create(this)
        Log.i("UncensoredLlm", "LlamaBro initialized")
    }

    companion object {
        @Volatile
        private var instance: UncensoredLlmApplication? = null

        fun getInstance(context: Context): UncensoredLlmApplication {
            return instance ?: (context.applicationContext as UncensoredLlmApplication).also { instance = it }
        }
    }
}

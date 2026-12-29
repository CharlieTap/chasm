package com.tap.chasm.di

import android.content.Context
import com.test.chasm.FibonacciService
import com.test.chasm.fibonacciService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.runBlocking

@ContributesTo(AppScope::class)
interface FibonacciProvider {
    @Provides
    fun provideFibonacciService(context: Context): FibonacciService {
        val bytes = context.assets.open("fibonacci.wasm").use { stream -> stream.readBytes() }
        return runBlocking { fibonacciService(bytes) }
    }
}

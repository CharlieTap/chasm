package com.tap.chasm.di

import com.test.chasm.TestService
import com.test.chasm.testService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.runBlocking
import java.io.FileNotFoundException

@ContributesTo(AppScope::class)
interface TestProvider {
    @Provides
    fun provideTestService(): TestService {
        val bytes = TestProvider::class.java.classLoader.getResourceAsStream("test.wasm")?.use {
            it.readBytes()
        } ?: throw FileNotFoundException("Could not find resource 'test.wasm' on the classpath")
        return runBlocking { testService(bytes) }
    }
}

package com.tap.chasm.di

import com.tap.chasm.createFactorialService
import com.tap.chasm.createGameService
import com.tap.chasm.createInteropService
import com.tap.chasm.createMixer
import com.tap.chasm.createStringService
import com.test.chasm.FactorialService
import com.test.chasm.GameService
import com.test.chasm.InteropService
import com.test.chasm.Mixer
import com.test.chasm.StringService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import kotlinx.coroutines.runBlocking

@ContributesTo(AppScope::class)
interface ConsumerProvider {
    @Provides
    fun factorialService(): FactorialService {
        return runBlocking { createFactorialService() }
    }

    @Provides
    fun stringService(): StringService {
        return runBlocking { createStringService() }
    }

    @Provides
    fun interopService(): InteropService {
        return runBlocking { createInteropService() }
    }

    @Provides
    fun gameService(): GameService {
        return runBlocking { createGameService() }
    }

    @Provides
    fun mixer(): Mixer {
        return runBlocking { createMixer() }
    }
}

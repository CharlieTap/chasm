package com.tap.chasm

import com.tap.chasm.binary.binaryLoaderFactory
import com.tap.chasm.imports.AudioImports
import com.tap.chasm.imports.GameImports
import com.tap.chasm.imports.MixerImports
import com.tap.chasm.imports.VideoImports
import com.test.chasm.FactorialService
import com.test.chasm.GameService
import com.test.chasm.InteropService
import com.test.chasm.Mixer
import com.test.chasm.StringService
import com.test.chasm.factorialService
import com.test.chasm.gameService
import com.test.chasm.interopService
import com.test.chasm.mixer
import com.test.chasm.stringService
import io.github.charlietap.chasm.system1.InMemoryFileSystem
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.WasiConfig

suspend fun createFactorialService(): FactorialService {

    val bytes = binaryLoaderFactory().load("factorial.wasm")

    return factorialService(bytes)
}

suspend fun createStringService(): StringService {

    val bytes = binaryLoaderFactory().load("truncate.wasm")

    return stringService(bytes)
}

suspend fun createInteropService(): InteropService {

    val bytes = binaryLoaderFactory().load("interop.wasm")

    return interopService(bytes)
}

suspend fun createGameService(): GameService {

    val bytes = binaryLoaderFactory().load("game.wasm")
    val levels = mapOf(1 to ByteArray(64) { index -> index.toByte() })
    val wasiConfig = WasiConfig(
        preopens = listOf(PreopenDirectory("saves")),
        fileSystem = InMemoryFileSystem(),
    )

    return gameService(bytes, GameImports(levels), wasiConfig)
}

suspend fun createMixer(): Mixer {

    val bytes = binaryLoaderFactory().load("mixer.wasm")

    return mixer(bytes, MixerImports(AudioImports(), VideoImports()))
}

@file:OptIn(ExperimentalChasmApi::class)

package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.ExperimentalChasmApi
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.exports
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.memory.growMemory
import io.github.charlietap.chasm.embedding.memory.readBytes
import io.github.charlietap.chasm.embedding.memory.writeBytes
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.ValueType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class JitTieringTest {

    @Test
    fun lateFramesRunAtArtCompiledSpeed() {

        assertLateFramesCompiled(RuntimeConfig(), "with no gcHeap")
        assertLateFramesCompiled(RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 16.MB))), "with a 16 MB gcHeap")
    }

    private fun assertLateFramesCompiled(
        config: RuntimeConfig,
        description: String,
    ) {

        val frameMicros = onLargeStack { renderFrames(config) }
        val medianLateFrameMicros = frameMicros.takeLast(LATE_FRAME_COUNT).sorted()[LATE_FRAME_COUNT / 2]

        assertTrue(
            medianLateFrameMicros <= MAX_LATE_FRAME_MICROS,
            "late frames $description take ${medianLateFrameMicros / 1_000} ms; ART-compiled frames stay under ${MAX_LATE_FRAME_MICROS / 1_000} ms",
        )
    }

    private fun renderFrames(config: RuntimeConfig): List<Long> {
        val module = dexModule(resourceBytes(LUNABOY_WASM), config)
        val store = store(module)
        val printChar = function(store, FunctionType(ResultType(listOf(ValueType.Number(NumberType.I32))), ResultType(emptyList()))) { _, _ -> }
        val instance = runBlocking { instance(store, module, listOf(Import("spectest", "print_char", printChar))) }.expect("instance")
        val memory = checkNotNull(exports(instance).memory("moonbit.memory"))
        val rom = fixtureRom()
        growMemory(memory, 1)
        writeBytes(memory, 0, rom)
        invoke(instance, "init_extern", listOf(I32(rom.size))).expect("init")

        val frameMicros = List(FRAME_COUNT) {
            val start = System.nanoTime()
            invoke(instance, "run_frame_extern").expect("frame")
            (System.nanoTime() - start) / 1_000
        }

        val renderedPixel = readBytes(memory, ByteArray(4), RENDERED_BLACK_PIXEL_OFFSET, 4)
        assertContentEquals(BLACK_PIXEL, renderedPixel)

        return frameMicros
    }

    private fun fixtureRom(): ByteArray {
        val fixture = Json.parseToJsonElement(resourceBytes(LUNABOY_FIXTURE).decodeToString()).jsonObject
        val steps = fixture.getValue("tests").jsonArray.single().jsonObject.getValue("steps").jsonArray
        val romWrite = steps.map { step -> step.jsonObject }.first { step -> step.getValue("type").jsonPrimitive.content == "memory.write" }
        return Base64.decode(romWrite.getValue("bytes").jsonObject.getValue("value").jsonPrimitive.content)
    }

    private companion object {
        const val LUNABOY_WASM = "corpus/3.0/moonbit_lunaboy.wasm"
        const val LUNABOY_FIXTURE = "corpus/3.0/moonbit_lunaboy.json"
        const val FRAME_COUNT = 60
        const val LATE_FRAME_COUNT = 10
        const val MAX_LATE_FRAME_MICROS = 300_000L
        const val RENDERED_BLACK_PIXEL_OFFSET = 10560
        val BLACK_PIXEL = byteArrayOf(0, 0, 0, -1)
    }
}

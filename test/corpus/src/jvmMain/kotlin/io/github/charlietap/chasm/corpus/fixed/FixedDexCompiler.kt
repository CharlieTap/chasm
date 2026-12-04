package io.github.charlietap.chasm.corpus.fixed

import io.github.charlietap.chasm.dex.CompileConfig
import io.github.charlietap.chasm.dex.DexOutput
import io.github.charlietap.chasm.dex.compile
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.corpus.lib.fixed.FixedDexCompileResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.io.path.Path

fun main(arguments: Array<String>) {
    runBlocking {
        arguments.toList().chunked(2).forEach { (wasm, jar) ->

            val config = CompileConfig(FIXED_CLASS_NAME)
            val result = when (val compiled = compile(Path(wasm), DexOutput.jar(Path(jar)), config)) {
                is ChasmResult.Success -> FixedDexCompileResult.Compiled(jar, config.className, config.toString())
                is ChasmResult.Error -> FixedDexCompileResult.Failed(jar, compiled.error.toString())
            }

            println(Json.encodeToString(FixedDexCompileResult.serializer(), result))
        }
    }
}

private const val FIXED_CLASS_NAME = "io.github.charlietap.chasm.corpus.dex.Fixed"

package io.github.charlietap.chasm.corpus

import androidx.test.platform.app.InstrumentationRegistry
import io.github.charlietap.chasm.corpus.engine.COMPILED
import io.github.charlietap.chasm.corpus.engine.Dex
import io.github.charlietap.chasm.corpus.engine.FixedJarDexArtifacts
import io.github.charlietap.chasm.corpus.engine.Interpreter
import io.github.charlietap.chasm.corpus.engine.JarDexArtifacts
import io.github.charlietap.chasm.corpus.engine.MemoryDexArtifacts
import io.github.charlietap.corpus.lib.CorpusResult
import io.github.charlietap.corpus.lib.CorpusRunner
import io.github.charlietap.corpus.lib.CorpusSettings
import io.github.charlietap.corpus.lib.DexInputKind
import io.github.charlietap.corpus.lib.ResourceCorpusFileReader
import io.github.charlietap.corpus.lib.measurement.MeasurementWriter
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

actual class PlatformCorpusRunner actual constructor(
    version: String,
    path: String,
    settings: CorpusSettings,
) : CorpusRunner {

    private val runner: ChasmCorpusRunner

    init {

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val json = Json { ignoreUnknownKeys = true }
        val writer = InstrumentationMeasurementWriter(instrumentation, Json)
        val dex = if (measuresEngine(settings, COMPILED)) {
            dexEngine(version, path, settings.dexInput, writer, json)
        } else {
            null
        }

        runner = ChasmCorpusRunner(
            version = version,
            path = path,
            measurers = measurers(setOfNotNull(Interpreter(), dex?.engine), settings, ::NoSettling),
            reader = ResourceCorpusFileReader(),
            writer = dex?.writer ?: writer,
            thread = MeasurementThread(
                thread = LargeStackThread(),
                scheduling = AndroidThreadScheduling(),
                conditions = InstrumentationThreadConditions(instrumentation),
            ),
            json = json,
        )
    }

    actual override fun run(): CorpusResult {
        return runner.run()
    }

    private fun dexEngine(
        version: String,
        path: String,
        dexInput: DexInputKind,
        writer: MeasurementWriter,
        json: Json,
    ): DexEngine {
        return when (dexInput) {
            DexInputKind.JAR -> DexEngine(Dex(jarArtifacts), writer)
            DexInputKind.MEMORY -> DexEngine(Dex(MemoryDexArtifacts(moduleCount)), writer)
            DexInputKind.FIXED -> fixedJarEngine(version, path, writer, json)
        }
    }

    private fun fixedJarEngine(
        version: String,
        path: String,
        writer: MeasurementWriter,
        json: Json,
    ): DexEngine {

        val jar = FixedDexJars(ResourceCorpusFileReader(), fixedDirectory, json).jar(version, path)

        return DexEngine(Dex(FixedJarDexArtifacts(jar.path, jar.className)), FixedJarMeasurementWriter(writer, jar.materialised))
    }

    private class DexEngine(
        val engine: Dex,
        val writer: MeasurementWriter,
    )

    private companion object {
        val moduleCount = AtomicInteger()

        val filesDirectory: File by lazy {
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir
        }

        val jarArtifacts: JarDexArtifacts by lazy {

            val directory = File(filesDirectory, "corpus-dex")
            directory.deleteRecursively()
            directory.mkdirs()

            JarDexArtifacts(directory, moduleCount)
        }

        val fixedDirectory: File by lazy {

            val directory = File(filesDirectory, "corpus-fixed")
            directory.mkdirs()

            directory
        }
    }
}

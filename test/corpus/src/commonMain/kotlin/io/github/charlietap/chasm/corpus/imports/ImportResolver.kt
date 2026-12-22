package io.github.charlietap.chasm.corpus.imports

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.corpus.CorpusTimingRecorder
import io.github.charlietap.chasm.corpus.failure
import io.github.charlietap.chasm.corpus.value.defaultValue
import io.github.charlietap.chasm.corpus.value.parseFixtureValue
import io.github.charlietap.chasm.corpus.wasi.CorpusWasiFactory
import io.github.charlietap.chasm.embedding.global
import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Global
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.runtime.type.ExternalType
import io.github.charlietap.corpus.lib.CorpusResult
import io.github.charlietap.corpus.lib.fixture.Fixture
import io.github.charlietap.corpus.lib.fixture.FixtureImport
import io.github.charlietap.corpus.lib.fixture.FixtureTest

internal typealias ImportResolver = (Fixture, Store, Module, FixtureTest?, CorpusTimingRecorder) -> Result<ImportResolution, CorpusResult>

internal fun ImportResolver(
    fixture: Fixture,
    store: Store,
    module: Module,
    test: FixtureTest?,
    timings: CorpusTimingRecorder,
): Result<ImportResolution, CorpusResult> {
    return ImportResolver(
        fixture = fixture,
        store = store,
        module = module,
        test = test,
        timings = timings,
        wasiFactory = ::CorpusWasiFactory,
        stubFunctionFactory = ::StubFunctionFactory,
    )
}

private fun ImportResolver(
    fixture: Fixture,
    store: Store,
    module: Module,
    test: FixtureTest?,
    timings: CorpusTimingRecorder,
    wasiFactory: CorpusWasiFactory,
    stubFunctionFactory: StubFunctionFactory,
): Result<ImportResolution, CorpusResult> {
    val imports = mutableListOf<Import>()
    val memories = mutableMapOf<String, Memory>()
    val globals = mutableMapOf<String, Global>()
    val captures = mutableMapOf<String, ImportCapture>()
    val hasWasiImports = module.imports.any { definition -> definition.moduleName == WASI_MODULE }

    val wasiHost = test?.host?.wasiPreview1
    if (wasiHost == null && hasWasiImports) {
        return Err(CorpusResult.Skipped(fixture.name, "WASI Preview 1 imports require fixture host config"))
    }

    val wasi = if (wasiHost != null && hasWasiImports) {
        when (val created = wasiFactory(store, wasiHost)) {
            is ChasmResult.Success -> created.result
            is ChasmResult.Error -> return Err(fixture.failure("instantiate", "failed to create WASI", created.error.toString()))
        }
    } else {
        null
    }
    imports += wasi?.imports(module).orEmpty()

    val provided = imports.map { import -> import.moduleName to import.entityName }.toMutableSet()

    module.imports.forEach { definition ->
        if (definition.moduleName == WASI_MODULE) {
            return@forEach
        }
        if ((definition.moduleName to definition.entityName) in provided) {
            return@forEach
        }

        val fixtureImport = fixture.findImport(definition)
        when (val type = definition.type) {
            is ExternalType.Function -> {
                val function = stubFunctionFactory(store, type.functionType, fixtureImport, captures, timings)
                imports += Import(definition.moduleName, definition.entityName, function)
            }
            is ExternalType.Global -> {
                val value = fixtureImport?.stub?.value?.let(::parseFixtureValue) ?: defaultValue(type.globalType.valueType)
                val imported = global(store, type.globalType, value)
                globals[definition.key()] = imported
                imports += Import(definition.moduleName, definition.entityName, imported)
            }
            is ExternalType.Memory -> {
                val imported = memory(store, type.memoryType)
                memories[definition.key()] = imported
                imports += Import(definition.moduleName, definition.entityName, imported)
            }
            is ExternalType.Table -> {
                wasi?.close()
                return Err(CorpusResult.Skipped(fixture.name, "table imports are not supported yet: ${definition.key()}"))
            }
            is ExternalType.Tag -> {
                wasi?.close()
                return Err(CorpusResult.Skipped(fixture.name, "tag imports are not supported yet: ${definition.key()}"))
            }
        }
        provided += definition.moduleName to definition.entityName
    }

    return Ok(ImportResolution(imports, memories, globals, wasi, captures))
}

private fun Fixture.findImport(
    definition: ImportDefinition,
): FixtureImport? {
    return imports.firstOrNull { import ->
        import.module == definition.moduleName && import.name == definition.entityName
    }
}

private fun ImportDefinition.key(): String {
    return "$moduleName.$entityName"
}

private const val WASI_MODULE = "wasi_snapshot_preview1"

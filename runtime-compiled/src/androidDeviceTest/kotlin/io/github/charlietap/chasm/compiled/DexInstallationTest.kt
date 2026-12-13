package io.github.charlietap.chasm.compiled

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.compiler.backend.dex.DexOptions
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.NumberValue.I64
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class DexInstallationTest {

    @Test
    fun a_module_of_sixteen_thousand_functions_in_two_entry_shapes_loads_from_eight_files_and_runs() {

        val className = dexClassName()
        val lowered = lower(twoShapeModule(narrow = NARROW_FUNCTIONS, wide = WIDE_FUNCTIONS), className, DexOptions(entryClass = className, byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET))
        val loaded = module(DexInput.memory(lowered.dex, lowered.resources), className).expect("loads")
        val instance = runBlocking { instance(store(loaded), loaded) }.expect("instantiates")

        assertEquals(EIGHT_FILES, lowered.dex.size)
        assertEquals(listOf(I32(5 + STEP_SUM)), function(instance, FIRST_NARROW)(listOf(I32(5))).expect(FIRST_NARROW))
        assertEquals(listOf(I64(7L + STEP_SUM)), function(instance, LAST_WIDE)(listOf(I64(7))).expect(LAST_WIDE))
    }

    @Test
    fun a_module_whose_only_bound_fields_sit_in_later_binding_parts_reads_them() {

        val className = dexClassName()
        val options = DexOptions(entryClass = className, byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET, bindingLimits = SPARSE_LIMITS)
        val lowered = lower(resourceBytes("modules/sparse_binding.wasm"), className, options)
        val loaded = module(DexInput.memory(lowered.dex, lowered.resources), className).expect("loads")
        val instance = runBlocking { instance(store(loaded), loaded) }.expect("instantiates")

        assertEquals(listOf(I32(LATE_GLOBAL + 2 * 5)), function(instance, "read_late")(listOf(I32(5))).expect("read_late"))
    }

    private fun lower(
        bytes: ByteArray,
        className: String,
        options: DexOptions,
    ): LoweredDex {

        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, bytes).getOrElse { failure -> error("$failure") }
        val module = WasmModuleValidator(config, decoded).getOrElse { failure -> error("$failure") }
        val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = false, devirtualiseIndirectCalls = false)
            .getOrElse { failure -> error("$failure") }
        val executor = CallerParticipatingParallelTaskExecutor(Dispatchers.Default, LOWERING_WORKERS)

        return lowerDex(module, code, options.copy(entryClass = className, runtime = RuntimeConfig()), SourceLocations.Unrecorded, executor)
    }

    private fun twoShapeModule(
        narrow: Int,
        wide: Int,
    ): ByteArray {

        val functions = narrow + wide
        val types = listOf<Byte>(0x02, 0x60, 0x01, 0x7f, 0x01, 0x7f, 0x60, 0x01, 0x7e, 0x01, 0x7e)
        val declarations = ArrayList<Byte>().apply {
            addAll(leb(functions))
            repeat(narrow) { add(0x00) }
            repeat(wide) { add(0x01) }
        }
        val exports = ArrayList<Byte>().apply {
            addAll(leb(2))
            addAll(exportedFunction(FIRST_NARROW, 0))
            addAll(exportedFunction(LAST_WIDE, functions - 1))
        }
        val narrowBody = body(add = I32_ADD, constant = I32_CONST)
        val wideBody = body(add = I64_ADD, constant = I64_CONST)
        val code = ArrayList<Byte>().apply {
            addAll(leb(functions))
            repeat(narrow) {
                addAll(leb(narrowBody.size))
                addAll(narrowBody)
            }
            repeat(wide) {
                addAll(leb(wideBody.size))
                addAll(wideBody)
            }
        }

        return (MAGIC_AND_VERSION + section(TYPE_SECTION, types) + section(FUNCTION_SECTION, declarations) + section(EXPORT_SECTION, exports) + section(CODE_SECTION, code)).toByteArray()
    }

    private fun exportedFunction(
        name: String,
        index: Int,
    ): List<Byte> {

        val bytes = name.encodeToByteArray().toList()

        return leb(bytes.size) + bytes + EXPORT_FUNCTION + leb(index)
    }

    private fun body(
        add: Byte,
        constant: Byte,
    ): List<Byte> {

        val instructions = ArrayList<Byte>()
        instructions += NO_LOCALS
        instructions += LOCAL_GET
        instructions += 0x00
        repeat(STEPS_PER_FUNCTION) { step ->
            instructions += constant
            instructions += (step + 1).toByte()
            instructions += add
        }
        instructions += END

        return instructions
    }

    private fun section(
        id: Byte,
        content: List<Byte>,
    ): List<Byte> {
        return listOf(id) + leb(content.size) + content
    }

    private fun leb(value: Int): List<Byte> {

        val bytes = ArrayList<Byte>()
        var rest = value
        do {
            val low = rest and 0x7f
            rest = rest ushr 7
            bytes += (if (rest != 0) low or 0x80 else low).toByte()
        } while (rest != 0)

        return bytes
    }

    private companion object {
        const val NARROW_FUNCTIONS = 7_999
        const val WIDE_FUNCTIONS = 8_001
        const val EIGHT_FILES = 8
        const val STEPS_PER_FUNCTION = 12
        const val STEP_SUM = STEPS_PER_FUNCTION * (STEPS_PER_FUNCTION + 1) / 2
        const val FIRST_NARROW = "first_narrow"
        const val LAST_WIDE = "last_wide"
        const val LATE_GLOBAL = 40
        const val LOWERING_WORKERS = 2
        const val TYPE_SECTION: Byte = 1
        const val FUNCTION_SECTION: Byte = 3
        const val EXPORT_SECTION: Byte = 7
        const val CODE_SECTION: Byte = 10
        const val EXPORT_FUNCTION: Byte = 0x00
        const val NO_LOCALS: Byte = 0x00
        const val LOCAL_GET: Byte = 0x20
        const val END: Byte = 0x0b
        const val I32_CONST: Byte = 0x41
        const val I32_ADD: Byte = 0x6a
        const val I64_CONST: Byte = 0x42
        const val I64_ADD: Byte = 0x7c
        val MAGIC_AND_VERSION = listOf<Byte>(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00)
        val SPARSE_LIMITS = BindingLimits(fieldsPerClass = 4, fieldsPerMethod = 2)
    }
}

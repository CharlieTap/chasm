package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.system1.Wasi
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.imports
import kotlinx.coroutines.await
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.js.js

private val exportCaller: JsAny = js(
    """(function (target, values, results, severalResults) {
        try {
            var value = target.apply(null, values);
            if (severalResults) {
                for (var index = 0; index < value.length; index++) results[index] = value[index];
            } else {
                results[0] = value;
            }
            return null;
        } catch (error) {
            return String(error);
        }
    })""",
)

internal expect fun getLong(
    values: JsAny,
    index: Int,
): Long

internal expect fun setLong(
    values: JsAny,
    index: Int,
    value: Long,
)

internal expect fun getReference(
    values: JsAny,
    index: Int,
): Any?

internal expect fun setReference(
    values: JsAny,
    index: Int,
    value: Any?,
)

@InternalChasmApi
public actual suspend fun <T> instantiate(
    binary: ByteArray,
    imports: List<FunctionImport>,
    wasiConfig: WasiConfig?,
    stacktraces: Boolean,
    created: (ModuleInstance) -> T,
): T {

    lateinit var instance: JsAny

    val bytes = toUint8Array(binary)
    val failures = HostFailures()
    val instantiation = Instantiation()
    var wasi: Wasi? = null

    try {

        val opened = wasiConfig?.let { config -> openWasi(config) }
        wasi = opened

        val functions = opened?.imports { instance } ?: emptyObject()
        val trap = trapFunction()
        for (import in imports) {
            val call = HostCall(arguments = emptyArray(), results = emptyArray())
            addImport(functions, import.moduleName, import.entityName, trap, call.arguments, call.results) {
                try {
                    instantiation.checkFinished(import)
                    import.function(call)
                    true
                } catch (failure: Throwable) {
                    failures.add(failure)
                    false
                }
            }
        }

        val compiled = compileModule(bytes).await<JsAny>()
        errorOf(compiled)?.let { message -> throw IllegalStateException("Failed to decode binary: $message") }

        val instantiated = instantiateModule(valueOf(compiled), functions).await<JsAny>()
        failures.rethrow()
        errorOf(instantiated)?.let { message -> throw IllegalStateException("Failed to instantiate module: $message") }
        instance = valueOf(instantiated)
        instantiation.finish()

        return created(ModuleInstance(instance, opened, failures))
    } catch (failure: Throwable) {
        wasi?.close()
        throw failure
    }
}

@InternalChasmApi
public actual class ModuleInstance internal constructor(
    private val instance: JsAny,
    private val wasi: Wasi?,
    private val failures: HostFailures,
) {

    public actual val exitCode: Int?
        get() {
            return wasi?.exitCode
        }

    public actual fun function(
        name: String,
        resultCount: Int,
    ): UnboxedCall {

        val function = exportOf(instance, name) ?: throw IllegalArgumentException("the instance exports no function named $name")

        return UnboxedCall(name, function, resultCount > 1, failures)
    }

    public actual fun global(name: String): Global {
        return Global(export(name, "global"))
    }

    public actual fun memory(name: String): Memory {
        return WebMemory(export(name, "memory"))
    }

    private fun export(
        name: String,
        kind: String,
    ): JsAny {
        return exportOf(instance, name) ?: error("Failed to find $kind export with name $name")
    }
}

@InternalChasmApi
public actual class UnboxedCall internal constructor(
    private val name: String,
    private val function: JsAny,
    private val severalResults: Boolean,
    private val failures: HostFailures,
) {

    private val arguments = emptyArray()

    private val results = emptyArray()

    public actual fun writeI32(
        index: Int,
        value: Int,
    ) {
        setInt(arguments, index, value)
    }

    public actual fun writeI64(
        index: Int,
        value: Long,
    ) {
        setLong(arguments, index, value)
    }

    public actual fun writeF32(
        index: Int,
        value: Float,
    ) {
        setDouble(arguments, index, value.toDouble())
    }

    public actual fun writeF64(
        index: Int,
        value: Double,
    ) {
        setDouble(arguments, index, value)
    }

    public actual fun writeReference(
        index: Int,
        value: Any?,
    ) {
        setReference(arguments, index, value)
    }

    public actual fun invoke() {

        val error = callExport(exportCaller, function, arguments, results, severalResults)
        failures.rethrow()

        if (error != null) {
            throw IllegalStateException("Failed to invoke function $name: $error")
        }
    }

    public actual fun readI32(index: Int): Int {
        return getInt(results, index)
    }

    public actual fun readI64(index: Int): Long {
        return getLong(results, index)
    }

    public actual fun readF32(index: Int): Float {
        return getDouble(results, index).toFloat()
    }

    public actual fun readF64(index: Int): Double {
        return getDouble(results, index)
    }

    public actual fun readReference(index: Int): Any? {
        return getReference(results, index)
    }
}

@InternalChasmApi
public actual class HostCall internal constructor(
    internal val arguments: JsAny,
    internal val results: JsAny,
) {

    public actual fun readI32(index: Int): Int {
        return getInt(arguments, index)
    }

    public actual fun readI64(index: Int): Long {
        return getLong(arguments, index)
    }

    public actual fun readF32(index: Int): Float {
        return getDouble(arguments, index).toFloat()
    }

    public actual fun readF64(index: Int): Double {
        return getDouble(arguments, index)
    }

    public actual fun readReference(index: Int): Any? {
        return getReference(arguments, index)
    }

    public actual fun writeI32(
        index: Int,
        value: Int,
    ) {
        setInt(results, index, value)
    }

    public actual fun writeI64(
        index: Int,
        value: Long,
    ) {
        setLong(results, index, value)
    }

    public actual fun writeF32(
        index: Int,
        value: Float,
    ) {
        setDouble(results, index, value.toDouble())
    }

    public actual fun writeF64(
        index: Int,
        value: Double,
    ) {
        setDouble(results, index, value)
    }

    public actual fun writeReference(
        index: Int,
        value: Any?,
    ) {
        setReference(results, index, value)
    }
}

@InternalChasmApi
public actual class Global internal constructor(
    private val global: JsAny,
) {

    private val slot = emptyArray()

    public actual fun readI32(): Int {
        return getGlobalInt(global)
    }

    public actual fun readI64(): Long {
        loadGlobal(global, slot)
        return getLong(slot, 0)
    }

    public actual fun readF32(): Float {
        return getGlobalDouble(global).toFloat()
    }

    public actual fun readF64(): Double {
        return getGlobalDouble(global)
    }

    public actual fun writeI32(value: Int) {
        setGlobalInt(global, value)
    }

    public actual fun writeI64(value: Long) {
        setLong(slot, 0, value)
        storeGlobal(global, slot)
    }

    public actual fun writeF32(value: Float) {
        setGlobalDouble(global, value.toDouble())
    }

    public actual fun writeF64(value: Double) {
        setGlobalDouble(global, value)
    }
}

private fun addImport(
    target: JsAny,
    module: String,
    name: String,
    trap: JsAny,
    values: JsAny,
    results: JsAny,
    body: () -> Boolean,
): Unit = js(
    """{
        target[module] = target[module] || {};
        target[module][name] = function () {
            for (var index = 0; index < arguments.length; index++) values[index] = arguments[index];
            if (!body()) trap();
            return results.length > 1 ? results : results[0];
        };
    }""",
)

private fun callExport(
    caller: JsAny,
    target: JsAny,
    values: JsAny,
    results: JsAny,
    severalResults: Boolean,
): String? = js("caller(target, values, results, severalResults)")

private fun compileModule(bytes: JsAny): Promise<JsAny> = js(
    """WebAssembly.compile(bytes).then(
        function (module) { return { value: module }; },
        function (error) { return { error: String(error) }; })""",
)

private fun instantiateModule(
    module: JsAny,
    imports: JsAny,
): Promise<JsAny> = js(
    """WebAssembly.instantiate(module, imports).then(
        function (instance) { return { value: instance }; },
        function (error) { return { error: String(error) }; })""",
)

private fun errorOf(outcome: JsAny): String? = js("outcome.error || null")

private fun valueOf(outcome: JsAny): JsAny = js("outcome.value")

private fun exportOf(
    instance: JsAny,
    name: String,
): JsAny? = js("instance.exports[name] || null")

private fun emptyObject(): JsAny = js("({})")

private fun emptyArray(): JsAny = js("[]")

private fun getInt(
    values: JsAny,
    index: Int,
): Int = js("values[index]")

private fun setInt(
    values: JsAny,
    index: Int,
    value: Int,
): Unit = js("{ values[index] = value; }")

private fun getDouble(
    values: JsAny,
    index: Int,
): Double = js("values[index]")

private fun setDouble(
    values: JsAny,
    index: Int,
    value: Double,
): Unit = js("{ values[index] = value; }")

private fun getGlobalInt(global: JsAny): Int = js("global.value")

private fun setGlobalInt(
    global: JsAny,
    value: Int,
): Unit = js("{ global.value = value; }")

private fun getGlobalDouble(global: JsAny): Double = js("global.value")

private fun setGlobalDouble(
    global: JsAny,
    value: Double,
): Unit = js("{ global.value = value; }")

private fun loadGlobal(
    global: JsAny,
    slot: JsAny,
): Unit = js("{ slot[0] = global.value; }")

private fun storeGlobal(
    global: JsAny,
    slot: JsAny,
): Unit = js("{ global.value = slot[0]; }")

private fun trapFunction(): JsAny = js(
    """new WebAssembly.Instance(new WebAssembly.Module(new Uint8Array([
    0, 97, 115, 109, 1, 0, 0, 0, 1, 4, 1, 96, 0, 0, 3, 2, 1, 0, 7, 8, 1, 4, 116, 114, 97, 112, 0, 0, 10, 5, 1, 3,
    0, 0, 11]))).exports.trap""",
)

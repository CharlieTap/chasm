package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.embedding.exports
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.global.readGlobal
import io.github.charlietap.chasm.embedding.global.writeGlobal
import io.github.charlietap.chasm.embedding.memory.copyMemory
import io.github.charlietap.chasm.embedding.memory.fillMemory
import io.github.charlietap.chasm.embedding.memory.growMemory
import io.github.charlietap.chasm.embedding.memory.memoryByteSize
import io.github.charlietap.chasm.embedding.memory.moveMemory
import io.github.charlietap.chasm.embedding.memory.readByte
import io.github.charlietap.chasm.embedding.memory.readBytes
import io.github.charlietap.chasm.embedding.memory.readDouble
import io.github.charlietap.chasm.embedding.memory.readFloat
import io.github.charlietap.chasm.embedding.memory.readInt
import io.github.charlietap.chasm.embedding.memory.readLong
import io.github.charlietap.chasm.embedding.memory.readNullTerminatedUtf8String
import io.github.charlietap.chasm.embedding.memory.readShort
import io.github.charlietap.chasm.embedding.memory.readUtf8String
import io.github.charlietap.chasm.embedding.memory.sizeMemory
import io.github.charlietap.chasm.embedding.memory.writeByte
import io.github.charlietap.chasm.embedding.memory.writeBytes
import io.github.charlietap.chasm.embedding.memory.writeDouble
import io.github.charlietap.chasm.embedding.memory.writeFloat
import io.github.charlietap.chasm.embedding.memory.writeInt
import io.github.charlietap.chasm.embedding.memory.writeLong
import io.github.charlietap.chasm.embedding.memory.writeShort
import io.github.charlietap.chasm.embedding.memory.writeUtf8String
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.host.HostFunctionException
import io.github.charlietap.chasm.host.HostModuleInstance
import io.github.charlietap.chasm.host.HostParameters
import io.github.charlietap.chasm.host.HostReferenceStack
import io.github.charlietap.chasm.host.HostResources
import io.github.charlietap.chasm.host.HostResults
import io.github.charlietap.chasm.host.HostStack
import io.github.charlietap.chasm.host.readF32
import io.github.charlietap.chasm.host.readF64
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.readI64
import io.github.charlietap.chasm.host.readReference
import io.github.charlietap.chasm.host.writeF32
import io.github.charlietap.chasm.host.writeF64
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.host.writeI64
import io.github.charlietap.chasm.host.writeReference
import io.github.charlietap.chasm.runtime.type.ExternalType
import io.github.charlietap.chasm.system1.Wasi
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.imports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import io.github.charlietap.chasm.embedding.instance as chasmInstance
import io.github.charlietap.chasm.embedding.shapes.Global as ChasmGlobal
import io.github.charlietap.chasm.embedding.shapes.Instance as ChasmInstance
import io.github.charlietap.chasm.embedding.shapes.Memory as ChasmMemory
import io.github.charlietap.chasm.embedding.shapes.UnboxedCall as ChasmUnboxedCall
import io.github.charlietap.chasm.host.HostFunction as ChasmHostFunction

@InternalChasmApi
public actual suspend fun <T> instantiate(
    binary: ByteArray,
    imports: List<FunctionImport>,
    wasiConfig: WasiConfig?,
    stacktraces: Boolean,
    created: (ModuleInstance) -> T,
): T {

    val bytes = binary.copyOf()
    var wasi: Wasi? = null

    try {

        val outcome = withContext(Dispatchers.IO) {
            runCatching {

                val module = loadModule(bytes, stacktraces)
                val store = moduleStore(module, stacktraces)
                val failures = HostFailures()
                val instantiation = Instantiation()
                val opened = wasiConfig?.let { config -> openWasi(config) }
                wasi = opened

                val importTypes = module.imports.associate { definition ->
                    (definition.moduleName to definition.entityName) to definition.type
                }
                val functions = imports.mapNotNull { import ->

                    val type = importTypes[import.moduleName to import.entityName] as? ExternalType.Function ?: return@mapNotNull null
                    val hostFunction = ChasmImportFunction(import, failures, instantiation)

                    Import(import.moduleName, import.entityName, function(store, type.functionType, hostFunction))
                }
                val wasiFunctions = opened?.imports(store, module).orEmpty()
                val instantiated = chasmInstance(store, module, functions + wasiFunctions)
                failures.rethrow()

                val instance = ModuleInstance(instantiated.expect("Failed to instantiate module"), opened, failures)
                instantiation.finish()

                created(instance)
            }
        }

        return outcome.getOrThrow()
    } catch (failure: Throwable) {
        wasi?.close()
        throw failure
    }
}

@InternalChasmApi
public actual class ModuleInstance internal constructor(
    private val instance: ChasmInstance,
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
        return UnboxedCall(name, function(instance, name).unboxed(), failures)
    }

    public actual fun global(name: String): Global {
        return Global(exports(instance).global(name) ?: error("Failed to find global export with name $name"))
    }

    public actual fun memory(name: String): Memory {
        return ChasmBackedMemory(exports(instance).memory(name) ?: error("Failed to find memory export with name $name"))
    }
}

@InternalChasmApi
public actual class UnboxedCall internal constructor(
    name: String,
    private val call: ChasmUnboxedCall,
    private val failures: HostFailures,
) {

    private val failureMessage = "Failed to invoke function $name"

    public actual fun writeI32(
        index: Int,
        value: Int,
    ) {
        call.writeI32(index, value)
    }

    public actual fun writeI64(
        index: Int,
        value: Long,
    ) {
        call.writeI64(index, value)
    }

    public actual fun writeF32(
        index: Int,
        value: Float,
    ) {
        call.writeF32(index, value)
    }

    public actual fun writeF64(
        index: Int,
        value: Double,
    ) {
        call.writeF64(index, value)
    }

    public actual fun writeReference(
        index: Int,
        value: Any?,
    ) {
        call.writeReference(index, value)
    }

    public actual fun invoke() {

        val outcome = call()
        failures.rethrow()

        outcome.expect(failureMessage)
    }

    public actual fun readI32(index: Int): Int {
        return call.readI32(index)
    }

    public actual fun readI64(index: Int): Long {
        return call.readI64(index)
    }

    public actual fun readF32(index: Int): Float {
        return call.readF32(index)
    }

    public actual fun readF64(index: Int): Double {
        return call.readF64(index)
    }

    public actual fun readReference(index: Int): Any? {
        return call.takeReference(index)
    }
}

@InternalChasmApi
public actual class Global internal constructor(
    private val global: ChasmGlobal,
) {

    public actual fun readI32(): Int {
        return readGlobal(global).toInt()
    }

    public actual fun readI64(): Long {
        return readGlobal(global)
    }

    public actual fun readF32(): Float {
        return Float.fromBits(readGlobal(global).toInt())
    }

    public actual fun readF64(): Double {
        return Double.fromBits(readGlobal(global))
    }

    public actual fun writeI32(value: Int) {
        writeGlobal(global, value.toLong())
    }

    public actual fun writeI64(value: Long) {
        writeGlobal(global, value)
    }

    public actual fun writeF32(value: Float) {
        writeGlobal(global, value.toRawBits().toLong())
    }

    public actual fun writeF64(value: Double) {
        writeGlobal(global, value.toRawBits())
    }
}

private class ChasmImportFunction(
    private val import: FunctionImport,
    private val failures: HostFailures,
    private val instantiation: Instantiation,
) : ChasmHostFunction {

    context(_: HostStack, _: HostReferenceStack, _: HostModuleInstance, _: HostResources)
    override fun invoke(
        parameters: HostParameters,
        results: HostResults,
    ) {
        try {
            instantiation.checkFinished(import)
            import.function(HostCall(contextOf<HostStack>(), contextOf<HostReferenceStack>(), parameters, results))
        } catch (failure: Throwable) {
            failures.add(failure)
            throw HostFunctionException("an import failed")
        }
    }
}

@InternalChasmApi
public actual class HostCall internal constructor(
    private val stack: HostStack,
    private val references: HostReferenceStack,
    private val parameters: HostParameters,
    private val results: HostResults,
) {

    public actual fun readI32(index: Int): Int {
        return context(stack) { parameters.readI32(index) }
    }

    public actual fun readI64(index: Int): Long {
        return context(stack) { parameters.readI64(index) }
    }

    public actual fun readF32(index: Int): Float {
        return context(stack) { parameters.readF32(index) }
    }

    public actual fun readF64(index: Int): Double {
        return context(stack) { parameters.readF64(index) }
    }

    public actual fun readReference(index: Int): Any? {
        return context(references) { parameters.readReference(index) }
    }

    public actual fun writeI32(
        index: Int,
        value: Int,
    ) {
        context(stack) { results.writeI32(index, value) }
    }

    public actual fun writeI64(
        index: Int,
        value: Long,
    ) {
        context(stack) { results.writeI64(index, value) }
    }

    public actual fun writeF32(
        index: Int,
        value: Float,
    ) {
        context(stack) { results.writeF32(index, value) }
    }

    public actual fun writeF64(
        index: Int,
        value: Double,
    ) {
        context(stack) { results.writeF64(index, value) }
    }

    public actual fun writeReference(
        index: Int,
        value: Any?,
    ) {
        context(references) { results.writeReference(index, value) }
    }
}

private class ChasmBackedMemory(
    private val memory: ChasmMemory,
) : Memory {

    override val pages: Int
        get() {
            return sizeMemory(memory)
        }

    override val byteSize: Int
        get() {
            return memoryByteSize(memory)
        }

    override fun grow(pagesToAdd: Int): Int {
        return growMemory(memory, pagesToAdd)
    }

    override fun readByte(pointer: Int): Byte {
        return readByte(memory, pointer)
    }

    override fun readShort(pointer: Int): Short {
        return readShort(memory, pointer)
    }

    override fun readInt(pointer: Int): Int {
        return readInt(memory, pointer)
    }

    override fun readLong(pointer: Int): Long {
        return readLong(memory, pointer)
    }

    override fun readFloat(pointer: Int): Float {
        return readFloat(memory, pointer)
    }

    override fun readDouble(pointer: Int): Double {
        return readDouble(memory, pointer)
    }

    override fun readUByte(pointer: Int): UByte {
        return readByte(memory, pointer).toUByte()
    }

    override fun readUShort(pointer: Int): UShort {
        return readShort(memory, pointer).toUShort()
    }

    override fun readUInt(pointer: Int): UInt {
        return readInt(memory, pointer).toUInt()
    }

    override fun readULong(pointer: Int): ULong {
        return readLong(memory, pointer).toULong()
    }

    override fun readBytes(
        buffer: ByteArray,
        memoryPointer: Int,
        bytesToRead: Int,
        bufferPointer: Int,
    ) {
        readBytes(memory, buffer, memoryPointer, bytesToRead, bufferPointer)
    }

    override fun readUtf8String(
        pointer: Int,
        stringLengthInBytes: Int,
    ): String {
        return readUtf8String(memory, pointer, stringLengthInBytes)
    }

    override fun readNullTerminatedUtf8String(pointer: Int): String {
        return readNullTerminatedUtf8String(memory, pointer)
    }

    override fun writeByte(
        pointer: Int,
        value: Byte,
    ) {
        writeByte(memory, pointer, value)
    }

    override fun writeShort(
        pointer: Int,
        value: Short,
    ) {
        writeShort(memory, pointer, value)
    }

    override fun writeInt(
        pointer: Int,
        value: Int,
    ) {
        writeInt(memory, pointer, value)
    }

    override fun writeLong(
        pointer: Int,
        value: Long,
    ) {
        writeLong(memory, pointer, value)
    }

    override fun writeFloat(
        pointer: Int,
        value: Float,
    ) {
        writeFloat(memory, pointer, value)
    }

    override fun writeDouble(
        pointer: Int,
        value: Double,
    ) {
        writeDouble(memory, pointer, value)
    }

    override fun writeBytes(
        pointer: Int,
        buffer: ByteArray,
        bufferPointer: Int,
        bytesToWrite: Int,
    ) {
        writeBytes(memory, pointer, buffer, bufferPointer, bytesToWrite)
    }

    override fun writeUtf8String(
        pointer: Int,
        string: String,
    ) {
        writeUtf8String(memory, pointer, string)
    }

    override fun fill(
        pointer: Int,
        value: Byte,
        bytesToFill: Int,
    ) {
        fillMemory(memory, pointer, value, bytesToFill)
    }

    override fun copy(
        sourcePointer: Int,
        destinationPointer: Int,
        bytesToCopy: Int,
        source: Memory,
    ) {
        copyMemory((source as ChasmBackedMemory).memory, sourcePointer, memory, destinationPointer, bytesToCopy)
    }

    override fun move(
        sourcePointer: Int,
        destinationPointer: Int,
        bytesToMove: Int,
        source: Memory,
    ) {
        moveMemory((source as ChasmBackedMemory).memory, sourcePointer, memory, destinationPointer, bytesToMove)
    }
}

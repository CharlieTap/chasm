package io.github.charlietap.chasm.embedding.compiled.internal

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.compiled.ManagedEngine
import io.github.charlietap.chasm.embedding.error.InstantiationError
import io.github.charlietap.chasm.embedding.error.InvocationError
import io.github.charlietap.chasm.embedding.internal.StoreRuntime
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Export
import io.github.charlietap.chasm.embedding.shapes.Exports
import io.github.charlietap.chasm.embedding.shapes.Function
import io.github.charlietap.chasm.embedding.shapes.Global
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Importable
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Table
import io.github.charlietap.chasm.embedding.shapes.Tag
import io.github.charlietap.chasm.embedding.shapes._engine
import io.github.charlietap.chasm.embedding.shapes._exports
import io.github.charlietap.chasm.embedding.shapes._function
import io.github.charlietap.chasm.embedding.shapes._global
import io.github.charlietap.chasm.embedding.shapes._instance
import io.github.charlietap.chasm.embedding.shapes._memory
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes._store
import io.github.charlietap.chasm.embedding.shapes._table
import io.github.charlietap.chasm.embedding.shapes._tag
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.HostGcFieldInfo
import io.github.charlietap.chasm.host.HostGcType
import io.github.charlietap.chasm.host.HostModuleInstance
import io.github.charlietap.chasm.host.UnsafeHostApi
import io.github.charlietap.chasm.reference.ArrayReference
import io.github.charlietap.chasm.reference.ExceptionReference
import io.github.charlietap.chasm.reference.FunctionReference
import io.github.charlietap.chasm.reference.StructReference
import io.github.charlietap.chasm.runtime.address.Address
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedFunction
import io.github.charlietap.chasm.runtime.compiled.gc.ManagedStore
import io.github.charlietap.chasm.runtime.compiled.gc.ReferenceGlobal
import io.github.charlietap.chasm.runtime.compiled.gc.ReferenceTable
import io.github.charlietap.chasm.runtime.encoder.RV_NULL
import io.github.charlietap.chasm.runtime.exception.HostRaisedWasmException
import io.github.charlietap.chasm.runtime.host.HostMemory
import io.github.charlietap.chasm.runtime.host.readNullTerminatedUtf8String
import io.github.charlietap.chasm.runtime.host.readUtf8String
import io.github.charlietap.chasm.runtime.host.writeUtf8String
import io.github.charlietap.chasm.runtime.instance.ExternalValue
import io.github.charlietap.chasm.runtime.instance.GlobalInstance
import io.github.charlietap.chasm.runtime.instance.MemoryInstance
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.ext.definedType
import io.github.charlietap.chasm.type.table.RTT

internal class ManagedStoreEngine(
    private val storeRuntime: StoreRuntime,
    private val managedStore: ManagedStore,
    instantiator: (ManagedInstances) -> ManagedInstantiator,
) : ManagedEngine,
    ManagedInstances {

    private val runtime = storeRuntime.store

    init {
        runtime.referenceStorage = managedStore
        managedStore.engine = this
    }

    private val objects = managedStore.objects

    private val values = LaneValues()

    private var exceptionTags = arrayOfNulls<Tag>(0)

    val store = _store(this)

    private val resources = ManagedHostResources(store)

    private val instantiator = instantiator(this)

    override fun addFuel(fuel: Long) {

        require(fuel >= 0) { "negative fuel $fuel" }

        storeRuntime.addFuel(fuel)
    }

    override fun resetFuel() {
        storeRuntime.resetFuel()
    }

    override fun remainingFuel(): Long {
        return storeRuntime.remainingFuel()
    }

    override fun interruptible(): Boolean {
        return storeRuntime.interruptible()
    }

    override fun interrupt(): Boolean {
        return storeRuntime.interrupt()
    }

    override fun collect() {
        Runtime.getRuntime().gc()
    }

    override fun function(
        type: FunctionType,
        function: HostFunction,
    ): Function {

        val rtt = managedStore.withTypes { types -> types.rtt(type.definedType()) }
        val host = ManagedHostFunction(type, managedStore.checks.results(rtt), function, this, resources)

        return _function(this, managedStore.withTypes { storeRuntime.function(rtt, host) }, type, null)
    }

    override fun memory(type: MemoryType): Memory {
        return memoryAt(storeRuntime.memory(type).address)
    }

    override fun global(
        type: GlobalType,
        value: ExecutionValue,
    ): Global {

        val reference = type.valueType as? ValueType.Reference
        if (reference == null) {
            return globalAt(allocateGlobal(type, values.number(type.valueType, value)))
        }

        val initial = values.reference(value)

        val word = managedStore.withTypes { types -> types.word(reference.referenceType) }
        require(managedStore.checks.check(word).accepts(initial)) { "the value does not match the global's type" }

        val global = globalAt(allocateGlobal(type, RV_NULL))
        managedStore.objects.globals.unsafeWriteGlobalReference(referenceGlobal(global), initial)

        return global
    }

    override fun table(
        type: TableType,
        initial: Any?,
    ): Table {

        val table = tableAt(managedStore.withTypes { storeRuntime.table(type, RV_NULL) }.address)
        val storage = referenceTable(table)

        managedStore.objects.tables.fillTable(storage, 0, initial, managedStore.objects.tables.sizeTable(storage))

        return table
    }

    override fun tag(type: TagType): Tag {
        return _tag(this, managedStore.withTypes { storeRuntime.tag(type) }, type)
    }

    override fun functionReference(function: Function): FunctionReference {

        require(function._engine() === this) { "the function belongs to a different store" }

        return managedStore.functions.at((function._payload() as ExternalValue.Function).address.address)
    }

    override suspend fun instance(
        module: Module,
        imports: List<Import>,
    ): ChasmResult<Instance, InstantiationError> {
        return when (val result = instantiator.instantiate(module, imports)) {
            is ChasmResult.Success -> {
                val instance = instanceOf(result.result.instance)
                val _ = exports(instance)
                ChasmResult.Success(instance)
            }
            is ChasmResult.Error -> result
        }
    }

    override fun exports(instance: Instance): Exports {

        val managed = managed(instance)

        val cached = managed.exports
        if (cached != null) {
            return cached
        }

        val exports = _exports(managed.module.exports.map { export -> Export(export.name.name, exported(managed, export.value)) })
        managed.exports = exports

        return exports
    }

    override fun function(
        instance: Instance,
        reference: FunctionReference,
    ): Function {

        val managed = managed(instance)
        require(reference is ManagedFunction && managedStore.functions.owns(reference)) { "the function reference belongs to a different store" }

        return callable(managed, Address.Function(reference.address))
    }

    override fun invoke(
        call: Any,
        words: LongArray,
        references: Array<Any?>,
    ): ChasmResult<Unit, InvocationError> {
        return (call as ObjectCall).call(words, references)
    }

    override fun sizeMemory(memory: Memory): Int {
        return memoryInstance(memory).type.limits.min.toInt()
    }

    override fun memoryByteSize(memory: Memory): Int {
        return linear(memory).byteSize
    }

    @OptIn(UnsafeHostApi::class)
    override fun unsafeBorrowMemory(memory: Memory): Any? {
        return memoryInstance(memory).unsafeBorrowStorage()
    }

    override fun growMemory(
        memory: Memory,
        pagesToAdd: Int,
    ): Int {
        return memoryInstance(memory).grow(pagesToAdd)
    }

    override fun readByte(
        memory: Memory,
        pointer: Int,
    ): Byte {
        return linear(memory).readI8(pointer)
    }

    override fun readShort(
        memory: Memory,
        pointer: Int,
    ): Short {
        return linear(memory).readI16(pointer)
    }

    override fun readInt(
        memory: Memory,
        pointer: Int,
    ): Int {
        return linear(memory).readI32(pointer)
    }

    override fun readLong(
        memory: Memory,
        pointer: Int,
    ): Long {
        return linear(memory).readI64(pointer)
    }

    override fun readFloat(
        memory: Memory,
        pointer: Int,
    ): Float {
        return linear(memory).readF32(pointer)
    }

    override fun readDouble(
        memory: Memory,
        pointer: Int,
    ): Double {
        return linear(memory).readF64(pointer)
    }

    override fun readBytes(
        memory: Memory,
        buffer: ByteArray,
        memoryPointer: Int,
        bytesToRead: Int,
        bufferPointer: Int,
    ): ByteArray {
        return linear(memory).read(buffer, memoryPointer, bytesToRead, bufferPointer)
    }

    override fun readUtf8String(
        memory: Memory,
        pointer: Int,
        stringLengthInBytes: Int,
    ): String {
        return linear(memory).readUtf8String(pointer, stringLengthInBytes)
    }

    override fun readNullTerminatedUtf8String(
        memory: Memory,
        pointer: Int,
    ): String {
        return linear(memory).readNullTerminatedUtf8String(pointer)
    }

    override fun writeByte(
        memory: Memory,
        pointer: Int,
        value: Byte,
    ) {
        linear(memory).writeI8(pointer, value)
    }

    override fun writeShort(
        memory: Memory,
        pointer: Int,
        value: Short,
    ) {
        linear(memory).writeI16(pointer, value)
    }

    override fun writeInt(
        memory: Memory,
        pointer: Int,
        value: Int,
    ) {
        linear(memory).writeI32(pointer, value)
    }

    override fun writeLong(
        memory: Memory,
        pointer: Int,
        value: Long,
    ) {
        linear(memory).writeI64(pointer, value)
    }

    override fun writeFloat(
        memory: Memory,
        pointer: Int,
        value: Float,
    ) {
        linear(memory).writeF32(pointer, value)
    }

    override fun writeDouble(
        memory: Memory,
        pointer: Int,
        value: Double,
    ) {
        linear(memory).writeF64(pointer, value)
    }

    override fun writeBytes(
        memory: Memory,
        pointer: Int,
        buffer: ByteArray,
        bufferPointer: Int,
        bytesToWrite: Int,
    ) {
        linear(memory).write(pointer, buffer, bufferPointer, bytesToWrite)
    }

    override fun writeUtf8String(
        memory: Memory,
        pointer: Int,
        string: String,
    ) {
        linear(memory).writeUtf8String(pointer, string)
    }

    override fun fillMemory(
        memory: Memory,
        pointer: Int,
        value: Byte,
        bytesToFill: Int,
    ) {
        linear(memory).fill(pointer, value, bytesToFill)
    }

    override fun copyMemory(
        source: Memory,
        sourcePointer: Int,
        destination: Memory,
        destinationPointer: Int,
        bytesToCopy: Int,
    ) {
        linear(destination).copy(sourcePointer, destinationPointer, bytesToCopy, linear(source))
    }

    override fun moveMemory(
        source: Memory,
        sourcePointer: Int,
        destination: Memory,
        destinationPointer: Int,
        bytesToMove: Int,
    ) {
        linear(destination).move(sourcePointer, destinationPointer, bytesToMove, linear(source))
    }

    override fun readGlobal(global: Global): Long {
        return managedStore.objects.globals.readGlobal(globalInstance(global))
    }

    override fun readGlobalReference(global: Global): Any? {
        return managedStore.objects.globals.readGlobalReference(referenceGlobal(global))
    }

    override fun writeGlobal(
        global: Global,
        value: Long,
    ) {
        managedStore.objects.globals.writeGlobal(globalInstance(global), value)
    }

    override fun writeGlobalReference(
        global: Global,
        value: Any?,
    ) {
        managedStore.objects.globals.writeGlobalReference(referenceGlobal(global), value)
    }

    override fun unsafeWriteGlobalReference(
        global: Global,
        value: Any?,
    ) {
        managedStore.objects.globals.unsafeWriteGlobalReference(referenceGlobal(global), value)
    }

    override fun sizeTable(table: Table): Int {
        return managedStore.objects.tables.sizeTable(referenceTable(table))
    }

    override fun growTable(
        table: Table,
        elementsToAdd: Int,
        initial: Any?,
    ): Int {
        return managedStore.objects.tables.growTable(referenceTable(table), elementsToAdd, initial)
    }

    override fun readTable(
        table: Table,
        index: Int,
    ): Any? {
        return managedStore.objects.tables.readTable(referenceTable(table), index)
    }

    override fun writeTable(
        table: Table,
        index: Int,
        value: Any?,
    ) {
        managedStore.objects.tables.writeTable(referenceTable(table), index, value)
    }

    override fun readTableElements(
        table: Table,
        buffer: Array<Any?>,
        elementIndex: Int,
        elementsToRead: Int,
        bufferIndex: Int,
    ): Array<Any?> {
        return managedStore.objects.tables.readTable(referenceTable(table), buffer, elementIndex, elementsToRead, bufferIndex)
    }

    override fun writeTableElements(
        table: Table,
        elementIndex: Int,
        buffer: Array<Any?>,
        bufferIndex: Int,
        elementsToWrite: Int,
    ) {
        managedStore.objects.tables.writeTable(referenceTable(table), elementIndex, buffer, bufferIndex, elementsToWrite)
    }

    override fun fillTable(
        table: Table,
        elementIndex: Int,
        value: Any?,
        elementsToFill: Int,
    ) {
        managedStore.objects.tables.fillTable(referenceTable(table), elementIndex, value, elementsToFill)
    }

    override fun copyTable(
        source: Table,
        sourceElementIndex: Int,
        destination: Table,
        destinationElementIndex: Int,
        elementsToCopy: Int,
    ) {
        managedStore.objects.tables.copyTable(referenceTable(source), sourceElementIndex, referenceTable(destination), destinationElementIndex, elementsToCopy)
    }

    override fun unsafeWriteTable(
        table: Table,
        index: Int,
        value: Any?,
    ) {
        managedStore.objects.tables.unsafeWriteTable(referenceTable(table), index, value)
    }

    override fun unsafeBorrowElements(table: Table): Array<Any?> {
        return managedStore.objects.tables.borrowElements(referenceTable(table))
    }

    override fun structType(struct: StructReference): HostGcType {
        return objects.structs.structType(struct)
    }

    override fun writeStructField(
        struct: StructReference,
        index: Int,
        value: Long,
    ) {
        objects.structs.writeStructField(struct, index, value)
    }

    override fun writeStructReference(
        struct: StructReference,
        index: Int,
        value: Any?,
    ) {
        objects.structs.writeStructReference(struct, index, value)
    }

    override fun unsafeWriteStructReference(
        struct: StructReference,
        index: Int,
        value: Any?,
    ) {
        objects.structs.unsafeWriteStructReference(struct, index, value)
    }

    override fun arrayType(array: ArrayReference): HostGcType {
        return objects.arrays.arrayType(array)
    }

    override fun arrayLength(array: ArrayReference): Int {
        return objects.arrays.arrayLength(array)
    }

    override fun readArrayElement(
        array: ArrayReference,
        index: Int,
    ): Long {
        return objects.arrays.readArrayElement(array, index)
    }

    override fun readArrayReference(
        array: ArrayReference,
        index: Int,
    ): Any? {
        return objects.arrays.readArrayReference(array, index)
    }

    override fun writeArrayElement(
        array: ArrayReference,
        index: Int,
        value: Long,
    ) {
        objects.arrays.writeArrayElement(array, index, value)
    }

    override fun writeArrayReference(
        array: ArrayReference,
        index: Int,
        value: Any?,
    ) {
        objects.arrays.writeArrayReference(array, index, value)
    }

    override fun unsafeWriteArrayReference(
        array: ArrayReference,
        index: Int,
        value: Any?,
    ) {
        objects.arrays.unsafeWriteArrayReference(array, index, value)
    }

    override fun readArrayElements(
        array: ArrayReference,
        offset: Int,
        destination: LongArray,
        destinationOffset: Int,
        count: Int,
    ) {
        objects.arrays.readArrayElements(array, offset, destination, destinationOffset, count)
    }

    override fun writeArrayElements(
        array: ArrayReference,
        offset: Int,
        source: LongArray,
        sourceOffset: Int,
        count: Int,
    ) {
        objects.arrays.writeArrayElements(array, offset, source, sourceOffset, count)
    }

    override fun fillArray(
        array: ArrayReference,
        offset: Int,
        count: Int,
        value: Long,
    ) {
        objects.arrays.fillArray(array, offset, count, value)
    }

    override fun copyArray(
        source: ArrayReference,
        sourceOffset: Int,
        destination: ArrayReference,
        destinationOffset: Int,
        count: Int,
    ) {
        objects.arrays.copyArray(source, sourceOffset, destination, destinationOffset, count)
    }

    override fun <T : Any> unsafeBorrow(
        array: ArrayReference,
        storage: Class<T>,
    ): T {
        return objects.arrays.borrow(array, storage)
    }

    override fun runtimeType(
        instance: Instance,
        typeIndex: Int,
    ): HostGcType {
        return runtime.heap.runtimeType(managed(instance).module, typeIndex)
    }

    override fun structFieldCount(type: HostGcType): Int {
        return managedStore.withTypes { runtime.heap.structFieldCount(type) }
    }

    override fun structFieldInfo(
        type: HostGcType,
        fieldIndex: Int,
    ): HostGcFieldInfo {
        return managedStore.withTypes { runtime.heap.structFieldInfo(type, fieldIndex) }
    }

    override fun arrayElementInfo(type: HostGcType): HostGcFieldInfo {
        return managedStore.withTypes { runtime.heap.arrayElementInfo(type) }
    }

    override fun isSubtype(
        actual: HostGcType,
        expected: HostGcType,
    ): Boolean {
        return managedStore.rtts.isSubType(RTT(actual.id), RTT(expected.id))
    }

    override fun allocateStruct(
        type: HostGcType,
        fields: LongArray,
        references: Array<Any?>,
    ): StructReference {
        return objects.structs.allocateStruct(type, fields, references)
    }

    override fun unsafeAllocateStruct(
        type: HostGcType,
        fields: LongArray,
        references: Array<Any?>,
    ): StructReference {
        return objects.structs.unsafeAllocateStruct(type, fields, references)
    }

    override fun allocateNumericArray(
        type: HostGcType,
        length: Int,
        initialValue: Long,
    ): ArrayReference {
        return objects.arrays.allocateArray(type, length, initialValue)
    }

    override fun allocateReferenceArray(
        type: HostGcType,
        length: Int,
        initialReference: Any?,
    ): ArrayReference {
        return objects.arrays.allocateArray(type, length, initialReference)
    }

    override fun allocateNumericArray(
        type: HostGcType,
        elements: LongArray,
        elementOffset: Int,
        elementCount: Int,
    ): ArrayReference {
        return objects.arrays.allocateArray(type, elements, elementOffset, elementCount)
    }

    override fun allocateReferenceArray(
        type: HostGcType,
        elements: Array<Any?>,
        elementOffset: Int,
        elementCount: Int,
    ): ArrayReference {
        return objects.arrays.allocateArray(type, elements, elementOffset, elementCount)
    }

    override fun unsafeAllocateArray(
        type: HostGcType,
        storage: Any,
    ): ArrayReference {
        return objects.arrays.unsafeAllocateArray(type, storage)
    }

    override fun createException(
        tag: Tag,
        words: LongArray,
        references: Array<Any?>,
    ): ExceptionReference {
        return objects.exceptions.createException(tagAddress(tag), words, references)
    }

    override fun exceptionTag(exception: ExceptionReference): Tag {

        val address = objects.exceptions.exceptionTag(exception)
        val cached = exceptionTags.getOrNull(address.address)
        if (cached != null) {
            return cached
        }

        val tag = tagAt(address)
        var tags = exceptionTags
        if (address.address >= tags.size) {
            tags = tags.copyOf(maxOf(address.address + 1, tags.size * 2))
        }
        tags[address.address] = tag
        exceptionTags = tags

        return tag
    }

    override fun payloadSize(exception: ExceptionReference): Int {
        return objects.exceptions.payloadSize(exception)
    }

    override fun readPayload(
        exception: ExceptionReference,
        index: Int,
    ): Long {
        return objects.exceptions.readPayload(exception, index)
    }

    override fun readPayloadReference(
        exception: ExceptionReference,
        index: Int,
    ): Any? {
        return objects.exceptions.readPayloadReference(exception, index)
    }

    override fun raise(exception: ExceptionReference): Nothing {
        objects.exceptions.raise(exception)
    }

    override fun raisePending(): Nothing {

        check(managedStore.pending.hasPending) { "no exception is pending" }

        throw HostRaisedWasmException.instance
    }

    override fun takePending(): ExceptionReference {
        return managedStore.pending.take()
    }

    override fun hasPending(): Boolean {
        return managedStore.pending.hasPending
    }

    override fun installed(
        module: ModuleInstance,
        config: RuntimeConfig,
    ): Instance {

        val instance = _instance(this, ManagedInstance(module, config, this))
        module.compiledInstance = ManagedModuleContext(instance)

        return instance
    }

    override fun instanceOf(module: ModuleInstance): Instance {
        return contextOf(module).instance
    }

    override fun contextOf(module: ModuleInstance): HostModuleInstance {
        return checkNotNull(module.compiledInstance as? ManagedModuleContext) { "the module was not instantiated by this engine" }
    }

    override fun memoryAt(address: Address.Memory): Memory {

        val instance = runtime.memories[address.address]

        return _memory(this, ManagedMemory(address, instance), instance.type)
    }

    override fun tableAt(address: Address.Table): Table {

        val instance = runtime.tables[address.address]
        val type = managedStore.withTypes { types -> types.publicTypes.tableType(instance.type) }

        return _table(this, ManagedTable(address, managedStore.referenceTable(instance)), type)
    }

    override fun globalAt(address: Address.Global): Global {

        val instance = runtime.globals[address.address]
        val payload = if (instance.type.isReference) {
            ReferenceManagedGlobal(address, managedStore.referenceGlobal(instance))
        } else {
            NumberManagedGlobal(address, instance)
        }

        return _global(this, payload, managedStore.withTypes { types -> types.publicTypes.globalType(instance.type) })
    }

    override fun tagAt(address: Address.Tag): Tag {

        val rtt = runtime.heap.tag(address).rtt
        val type = managedStore.withTypes { types -> types.publicTypes.definedType(rtt.value) }

        return _tag(this, ExternalValue.Tag(address), TagType(TagType.Attribute.Exception, type))
    }

    private fun allocateGlobal(
        type: GlobalType,
        value: Long,
    ): Address.Global {
        return managedStore.withTypes { storeRuntime.global(type, value) }.address
    }

    private fun exported(
        managed: ManagedInstance,
        value: ExternalValue,
    ): Importable {
        return when (value) {
            is ExternalValue.Function -> callable(managed, value.address)
            is ExternalValue.Memory -> memoryAt(value.address)
            is ExternalValue.Global -> globalAt(value.address)
            is ExternalValue.Table -> tableAt(value.address)
            is ExternalValue.Tag -> tagAt(value.address)
        }
    }

    private fun callable(
        managed: ManagedInstance,
        address: Address.Function,
    ): Function {

        val call = ObjectCall.prepare(storeRuntime, managed.module, managed.config, address, managedStore)

        return _function(this, ExternalValue.Function(address), call.type, call)
    }

    private fun managed(instance: Instance): ManagedInstance {

        require(instance._engine() === this) { "the instance belongs to a different store" }

        return instance._payload() as ManagedInstance
    }

    private fun memoryInstance(memory: Memory): MemoryInstance {

        require(memory._engine() === this) { "the memory belongs to a different store" }

        return (memory._payload() as ManagedMemory).instance
    }

    private fun linear(memory: Memory): HostMemory {
        return memoryInstance(memory).data
    }

    private fun referenceTable(table: Table): ReferenceTable {
        return managedTable(table).storage
    }

    private fun managedTable(table: Table): ManagedTable {

        require(table._engine() === this) { "the table belongs to a different store" }

        return table._payload() as ManagedTable
    }

    private fun referenceGlobal(global: Global): ReferenceGlobal {

        val payload = managedGlobal(global)
        require(payload is ReferenceManagedGlobal) { "the global holds a number" }

        return payload.storage
    }

    private fun globalInstance(global: Global): GlobalInstance {
        return when (val payload = managedGlobal(global)) {
            is NumberManagedGlobal -> payload.instance
            is ReferenceManagedGlobal -> payload.storage.instance
        }
    }

    private fun managedGlobal(global: Global): ManagedGlobal {

        require(global._engine() === this) { "the global belongs to a different store" }

        return global._payload() as ManagedGlobal
    }

    private fun tagAddress(tag: Tag): Address.Tag {

        require(tag._engine() === this) { "the tag belongs to a different store" }

        return (tag._payload() as ExternalValue.Tag).address
    }
}

package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.embedding.engine.Engine
import io.github.charlietap.chasm.host.HostGcType
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.runtime.encoder.RV_SHIFT_BITS
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_EXTERN
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_FUNCTION
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_I31
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_MASK
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_NULL
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.exception.InvocationException
import io.github.charlietap.chasm.runtime.instance.ElementInstance
import io.github.charlietap.chasm.runtime.instance.GlobalInstance
import io.github.charlietap.chasm.runtime.instance.TableInstance
import io.github.charlietap.chasm.runtime.reference.ReferenceStorage
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.DefinedType
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

internal class ManagedStore(
    private val store: Store,
) : ReferenceStorage,
    StoreRoots {

    private val globals = IdentityHashMap<GlobalInstance, ReferenceGlobal>()
    private val tables = IdentityHashMap<TableInstance, ReferenceTable>()
    private val segments = IdentityHashMap<ElementInstance, ReferenceSegment>()
    private val definedTypes = ConcurrentHashMap<Int, DefinedType>()

    lateinit var engine: Engine

    val functions = ManagedFunctions(store, this)

    val checks = StoreReferenceChecks(this, functions, store)

    val types = RttTypes(this, RttRegistry(this))

    val allocator = ManagedAllocator(store)

    val pending = PendingExceptionSlot()

    val heapLimit: HeapLimit? = store.gcHeapLimit?.let { limit ->
        HeapLimit(limit, store.allocation, this, StoreObjectOwner(store, types))
    }

    val objects = ManagedObjects(
        structs = StructOperations(types.layouts, allocator),
        arrays = ArrayOperations(types.layouts, allocator),
        exceptions = ExceptionOperations(store, checks, pending),
        tables = TableOperations(checks),
        globals = GlobalOperations(checks),
    )

    override fun initializeTable(
        table: TableInstance,
        element: ElementInstance,
        offset: Int,
        count: Int,
    ) {
        referenceSegment(element).elements.copyInto(referenceTable(table).elements, offset, 0, count)
    }

    override fun dropElement(element: ElementInstance) {
        referenceSegment(element).elements = emptyArray()
    }

    @Synchronized
    override fun visitRoots(visitor: ReferenceVisitor) {

        for (global in globals.values) {
            visitor.visit(global.value)
        }

        for (table in tables.values) {
            for (element in table.elements) {
                visitor.visit(element)
            }
        }

        for (segment in segments.values) {
            for (element in segment.elements) {
                visitor.visit(element)
            }
        }

        visitor.visit(pending.peek())
    }

    @Synchronized
    fun referenceGlobal(global: GlobalInstance): ReferenceGlobal {

        val storage = globals.getOrPut(global) {
            require(store.globals.any { candidate -> candidate === global }) { "not a global of this store" }
            ReferenceGlobal(decodeReference(global.value), global)
        }
        check(!storage.released) { "the global's instance has been dropped" }

        return storage
    }

    @Synchronized
    fun referenceTable(table: TableInstance): ReferenceTable {

        val storage = tables.getOrPut(table) {
            require(store.tables.any { candidate -> candidate === table }) { "not a table of this store" }
            ReferenceTable(
                Array(table.elements.size) { index -> decodeReference(table.elements[index]) },
                table,
                store.trapOnGrowthFailure,
            )
        }
        check(!storage.released) { "the table's instance has been dropped" }

        return storage
    }

    @Synchronized
    fun referenceSegment(element: ElementInstance): ReferenceSegment {
        return segments.getOrPut(element) { ReferenceSegment(Array(element.elements.size) { index -> decodeReference(element.elements[index]) }) }
    }

    private fun decodeReference(encoded: Long): Any? {

        val payload = encoded ushr RV_SHIFT_BITS
        return when (encoded and RV_TYPE_MASK) {
            RV_TYPE_NULL -> null
            RV_TYPE_I31 -> I31Reference(payload.toInt())
            RV_TYPE_FUNCTION -> functions.at(payload.toInt())
            RV_TYPE_EXTERN -> decodeReference(payload)
            else -> throw InvocationException(InvocationError.UnexpectedReferenceValue)
        }
    }

    @Synchronized
    override fun release(global: GlobalInstance) {

        val storage = globals[global] ?: return
        storage.value = null
        storage.released = true
    }

    @Synchronized
    override fun release(table: TableInstance) {

        val storage = tables[table] ?: return
        storage.elements = emptyArray()
        storage.released = true
    }

    @Synchronized
    override fun release(element: ElementInstance) {
        segments.remove(element)?.elements = emptyArray()
    }

    fun register(
        type: Int,
        definedType: DefinedType,
    ) {
        definedTypes.putIfAbsent(type, definedType)
    }

    fun definedType(type: HostGcType): DefinedType? {
        return definedTypes[type.id]
    }
}

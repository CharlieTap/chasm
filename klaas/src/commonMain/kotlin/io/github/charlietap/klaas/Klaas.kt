package io.github.charlietap.klaas

import io.github.charlietap.klaas.internal.ConstantPool
import io.github.charlietap.klaas.internal.FieldSink
import io.github.charlietap.klaas.internal.MAX_UNSIGNED_SHORT
import io.github.charlietap.klaas.internal.code.CodeEdits
import io.github.charlietap.klaas.internal.code.FrameTable
import io.github.charlietap.klaas.internal.code.SlotMaxima
import io.github.charlietap.klaas.internal.putU16
import io.github.charlietap.klaas.internal.putU32

public enum class KlaasCapacity(
    internal val poolBytes: Int,
    internal val poolConstants: Int,
    internal val poolTableSlots: Int,
    internal val poolSymbolSlots: Int,
    internal val codeBytes: Int,
) {
    Standard(
        poolBytes = 1 shl 14,
        poolConstants = 512,
        poolTableSlots = 2048,
        poolSymbolSlots = 1024,
        codeBytes = 1 shl 16,
    ),
    Small(
        poolBytes = 2048,
        poolConstants = 96,
        poolTableSlots = 256,
        poolSymbolSlots = 256,
        codeBytes = 2048,
    ),
}

public class KlaasOptions internal constructor() {

    public var classFileVersion: Int = 52

    public var initialCapacity: KlaasCapacity = KlaasCapacity.Standard
}

public class Klaas(
    configure: KlaasOptions.() -> Unit,
) {

    public constructor() : this({ })

    private val options: KlaasOptions = KlaasOptions().apply(configure)
    private val pool: ConstantPool = ConstantPool(options.initialCapacity)
    private val code: CodeEmitter = CodeEmitter(pool, FrameTable(), CodeEdits(), SlotMaxima(), options.initialCapacity)
    private val fields: FieldSink = FieldSink()

    private val version: Int = options.classFileVersion
    private var remap = IntArray(1024)
    private val fragmentMark = IntArray(ConstantPool.MARK_SIZE)
    private val memberMark = IntArray(ConstantPool.MARK_SIZE)
    private var generation = 0
    private var open = false

    init {
        require(options.classFileVersion in 52..70) { "classFileVersion must be 52..70: ${options.classFileVersion}" }
    }

    public fun beginClass(
        type: ClassType,
        superclass: ClassType = JvmType.Object,
        vararg interfaces: ClassType,
        access: ClassAccess = ClassAccess.PublicFinal,
        sourceFile: String? = null,
    ): ClassBuilder {

        require(interfaces.size <= MAX_UNSIGNED_SHORT) { "A class implements at most $MAX_UNSIGNED_SHORT interfaces: ${interfaces.size}" }
        begin(relocatable = false)

        val header = IntArray(4 + interfaces.size)
        try {
            header[0] = access.flags
            header[1] = pool.classRef(type)
            header[2] = pool.classRef(superclass)
            if (sourceFile != null) {
                header[3] = pool.utf8(sourceFile)
                pool.utf8(SOURCE_FILE)
            }
            for (index in interfaces.indices) {
                header[4 + index] = pool.classRef(interfaces[index])
            }
        } catch (failure: Throwable) {
            close()
            throw failure
        }

        return ClassBuilder(this, generation, type, header)
    }

    public fun beginFragment(): FragmentBuilder {
        begin(relocatable = true)
        return FragmentBuilder(this, generation)
    }

    private fun begin(relocatable: Boolean) {
        check(!open) { "A class or fragment is already open" }
        pool.clear()
        code.clear(relocatable)
        fields.clear(relocatable)
        open = true
        generation++
    }

    internal fun constantCount(generation: Int): Int {
        checkOpen(generation)
        return pool.count
    }

    internal fun memberBytes(generation: Int): Int {
        checkOpen(generation)
        return fields.size + code.end
    }

    internal fun addField(
        generation: Int,
        field: JvmField,
        access: Int,
    ) {

        checkAcceptsMembers(generation)
        ensureFieldRoom(1)

        pool.save(memberMark)
        try {
            val name = pool.utf8(field.name)
            fields.field(access, name, pool.utf8(field.type.descriptor))
        } catch (full: KlaasClassFullException) {
            pool.restore(memberMark)
            throw full
        }
    }

    internal fun declareMethod(
        generation: Int,
        method: JvmMethod,
        access: Int,
    ) {

        checkAcceptsMembers(generation)
        requireParameterSlots(method, MethodKind.Instance)
        ensureMethodRoom(1)

        pool.save(memberMark)
        try {
            code.declare(access, method)
        } catch (full: KlaasClassFullException) {
            pool.restore(memberMark)
            throw full
        }
    }

    internal fun beginMethod(
        generation: Int,
        method: JvmMethod,
        access: Int,
        kind: MethodKind,
        maxCodeBytes: Int,
    ): CodeEmitter {
        checkAcceptsMembers(generation)
        require(maxCodeBytes > 0) { "maxCodeBytes must be positive: $maxCodeBytes" }
        requireParameterSlots(method, kind)
        ensureMethodRoom(1)
        code.begin(access, method, kind, maxCodeBytes)
        return code
    }

    internal fun addFragment(
        generation: Int,
        fragment: ClassFragment,
    ) {

        checkAcceptsMembers(generation)
        ensureMethodRoom(fragment.methodCount)
        ensureFieldRoom(fragment.fieldCount)

        pool.save(fragmentMark)
        remap = try {
            pool.resolve(fragment.pool, remap)
        } catch (failure: KlaasException) {
            pool.restore(fragmentMark)
            throw failure
        }

        fields.add(fragment.fields, fragment.fieldCount, fragment.fieldSites, remap)
        code.add(fragment.methods, fragment.methodCount, fragment.methodSites, remap)
    }

    internal fun detach(generation: Int): ClassFragment {

        checkAcceptsMembers(generation)

        val fragment = ClassFragment(
            pool = pool.detach(),
            fields = fields.bytes.copyOf(fields.size),
            fieldCount = fields.count,
            fieldSites = fields.sites.copyOf(fields.siteCount),
            methods = code.arena.copyOf(code.end),
            methodCount = code.methodCount,
            methodSites = code.sites.copyOf(code.siteCount),
        )
        close()

        return fragment
    }

    internal fun finish(
        generation: Int,
        header: IntArray,
    ): ByteArray {

        checkAcceptsMembers(generation)

        val sourceFile = header[3]
        val sourceName = if (sourceFile == 0) 0 else pool.utf8(SOURCE_FILE)
        val interfaces = header.size - 4
        val size = 10 + pool.byteSize + 8 + interfaces * 2 + 2 + fields.size + 2 + code.end + 2 + (if (sourceFile == 0) 0 else 8)
        val bytes = ByteArray(size)

        putU32(bytes, 0, MAGIC)
        putU16(bytes, 4, 0)
        putU16(bytes, 6, version)
        putU16(bytes, 8, pool.count)

        var at = pool.writeTo(bytes, 10)
        putU16(bytes, at, header[0])
        putU16(bytes, at + 2, header[1])
        putU16(bytes, at + 4, header[2])
        putU16(bytes, at + 6, interfaces)
        at += 8
        for (index in 0 until interfaces) {
            putU16(bytes, at, header[4 + index])
            at += 2
        }

        putU16(bytes, at, fields.count)
        fields.bytes.copyInto(bytes, at + 2, 0, fields.size)
        at += 2 + fields.size

        putU16(bytes, at, code.methodCount)
        code.arena.copyInto(bytes, at + 2, 0, code.end)
        at += 2 + code.end

        if (sourceFile == 0) {
            putU16(bytes, at, 0)
        } else {
            putU16(bytes, at, 1)
            putU16(bytes, at + 2, sourceName)
            putU32(bytes, at + 4, 2)
            putU16(bytes, at + 8, sourceFile)
        }

        close()

        return bytes
    }

    internal fun abort(generation: Int) {
        if (!open || generation != this.generation) {
            return
        }
        code.abort()
        close()
    }

    private fun requireParameterSlots(
        method: JvmMethod,
        kind: MethodKind,
    ) {
        val slots = if (kind == MethodKind.Static) method.argumentSlots else method.argumentSlots + 1
        require(slots <= MAX_PARAMETER_SLOTS) { "A method's parameters, with this, take at most $MAX_PARAMETER_SLOTS slots: $method takes $slots" }
    }

    private fun ensureMethodRoom(added: Int) {
        if (code.methodCount + added > MAX_MEMBERS) {
            throw KlaasClassFullException("More than $MAX_MEMBERS methods in one class")
        }
    }

    private fun ensureFieldRoom(added: Int) {
        if (fields.count + added > MAX_MEMBERS) {
            throw KlaasClassFullException("More than $MAX_MEMBERS fields in one class")
        }
    }

    private fun checkAcceptsMembers(generation: Int) {
        checkOpen(generation)
        check(!code.isOpen) { "A method is still open" }
    }

    private fun checkOpen(generation: Int) {
        check(open && generation == this.generation) { "The class or fragment has been finished or aborted" }
    }

    private fun close() {
        open = false
        generation++
    }

    private companion object {
        const val MAGIC = 0xCAFEBABE.toInt()
        const val SOURCE_FILE = "SourceFile"
        const val MAX_MEMBERS = 65535
        const val MAX_PARAMETER_SLOTS = 255
    }
}

public sealed class KlaasException(
    message: String,
) : RuntimeException(message)

public class KlaasClassFullException internal constructor(
    message: String,
) : KlaasException(message)

public class KlaasMethodTooLargeException internal constructor(
    message: String,
    public val settledCodeBytes: Int?,
) : KlaasException(message)

public class KlaasBranchTooFarException internal constructor(
    message: String,
    public val settledCodeBytes: Int,
) : KlaasException(message)

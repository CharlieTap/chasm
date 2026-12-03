package io.github.charlietap.klaas

import io.github.charlietap.klaas.internal.grown
import kotlin.jvm.JvmInline

@JvmInline
public value class Label internal constructor(
    internal val handle: Long,
)

@JvmInline
public value class Locals internal constructor(
    internal val handle: Long,
)

@JvmInline
public value class CodeMark internal constructor(
    internal val handle: Long,
)

@JvmInline
public value class IntPatch(
    public val handle: Long,
)

@JvmInline
public value class LocalKind internal constructor(
    internal val bits: Int,
) {

    public companion object {
        public val Int: LocalKind = LocalKind(0 or (1 shl 4))
        public val Long: LocalKind = LocalKind(1 or (2 shl 4))
        public val Float: LocalKind = LocalKind(2 or (1 shl 4))
        public val Double: LocalKind = LocalKind(3 or (2 shl 4))
        public val Reference: LocalKind = LocalKind(4 or (1 shl 4))
    }
}

@JvmInline
public value class Condition internal constructor(
    internal val bits: Int,
) {

    public val opcode: Int
        get() {
            return bits and 0xFF
        }

    public companion object {
        public val Zero: Condition = Condition(0x99 or (1 shl 8))
        public val NotZero: Condition = Condition(0x9A or (1 shl 8))
        public val Negative: Condition = Condition(0x9B or (1 shl 8))
        public val NotNegative: Condition = Condition(0x9C or (1 shl 8))
        public val Positive: Condition = Condition(0x9D or (1 shl 8))
        public val NotPositive: Condition = Condition(0x9E or (1 shl 8))
        public val IntEqual: Condition = Condition(0x9F or (2 shl 8))
        public val IntNotEqual: Condition = Condition(0xA0 or (2 shl 8))
        public val IntLess: Condition = Condition(0xA1 or (2 shl 8))
        public val IntNotLess: Condition = Condition(0xA2 or (2 shl 8))
        public val IntGreater: Condition = Condition(0xA3 or (2 shl 8))
        public val IntNotGreater: Condition = Condition(0xA4 or (2 shl 8))
        public val SameReference: Condition = Condition(0xA5 or (2 shl 8))
        public val DifferentReference: Condition = Condition(0xA6 or (2 shl 8))
        public val Null: Condition = Condition(0xC6 or (1 shl 8))
        public val NotNull: Condition = Condition(0xC7 or (1 shl 8))
    }
}

@JvmInline
public value class FrameType internal constructor(
    internal val bits: Int,
) {

    public companion object {
        public val Top: FrameType = FrameType(0)
        public val Int: FrameType = FrameType(1)
        public val Float: FrameType = FrameType(2)
        public val Double: FrameType = FrameType(3)
        public val Long: FrameType = FrameType(4)
        public val Null: FrameType = FrameType(5)
        public val UninitializedThis: FrameType = FrameType(6)
    }
}

public class FrameTypes {

    internal var types = IntArray(16)
        private set

    public var size: Int = 0
        private set

    public fun add(type: FrameType) {
        if (size == types.size) {
            types = types.grown(size + 1)
        }
        types[size++] = type.bits
    }

    public fun clear() {
        size = 0
    }
}

public class LabelTable {

    private var handles = LongArray(16)

    public var size: Int = 0
        private set

    public fun add(label: Label) {
        if (size == handles.size) {
            handles = handles.grown(size + 1)
        }
        handles[size++] = label.handle
    }

    public operator fun get(index: Int): Label {
        require(index in 0 until size && handles[index] != EMPTY) { "No label at index $index" }
        return Label(handles[index])
    }

    public operator fun set(
        index: Int,
        label: Label,
    ) {
        require(index in 0 until size) { "Index $index is outside the table of $size" }
        handles[index] = label.handle
    }

    public operator fun contains(index: Int): Boolean {
        return index in 0 until size && handles[index] != EMPTY
    }

    public fun resize(size: Int) {
        require(size >= 0) { "A table size cannot be negative: $size" }
        if (size > handles.size) {
            handles = handles.grown(size)
        }
        if (size > this.size) {
            handles.fill(EMPTY, this.size, size)
        }
        this.size = size
    }

    public fun clear() {
        size = 0
    }
}

private const val EMPTY = -1L

@JvmInline
public value class ClassAccess internal constructor(
    internal val flags: Int,
) {

    public fun synthetic(): ClassAccess {
        return ClassAccess(flags or SYNTHETIC)
    }

    public companion object {
        public val Public: ClassAccess = ClassAccess(PUBLIC or SUPER)
        public val PublicFinal: ClassAccess = ClassAccess(PUBLIC or FINAL or SUPER)
        public val Abstract: ClassAccess = ClassAccess(PUBLIC or ABSTRACT or SUPER)
        public val Package: ClassAccess = ClassAccess(SUPER)
        public val PackageFinal: ClassAccess = ClassAccess(FINAL or SUPER)
        public val PackageAbstract: ClassAccess = ClassAccess(ABSTRACT or SUPER)
    }
}

@JvmInline
public value class MemberAccess internal constructor(
    internal val flags: Int,
) {

    public fun final(): MemberAccess {
        return MemberAccess(flags or FINAL)
    }

    public fun synthetic(): MemberAccess {
        return MemberAccess(flags or SYNTHETIC)
    }

    internal val isPrivate: Boolean
        get() {
            return flags and PRIVATE != 0
        }

    internal val isFinal: Boolean
        get() {
            return flags and FINAL != 0
        }

    internal val staticFlags: Int
        get() {
            return flags or STATIC
        }

    internal val nativeFlags: Int
        get() {
            return flags or NATIVE
        }

    internal val abstractFlags: Int
        get() {
            return flags or ABSTRACT
        }

    public companion object {
        public val Public: MemberAccess = MemberAccess(PUBLIC)
        public val Private: MemberAccess = MemberAccess(PRIVATE)
        public val Protected: MemberAccess = MemberAccess(PROTECTED)
        public val Package: MemberAccess = MemberAccess(0)
    }
}

private const val PUBLIC = 0x1
private const val PRIVATE = 0x2
private const val PROTECTED = 0x4
private const val STATIC = 0x8
private const val FINAL = 0x10
private const val SUPER = 0x20
private const val NATIVE = 0x100
private const val ABSTRACT = 0x400
private const val SYNTHETIC = 0x1000

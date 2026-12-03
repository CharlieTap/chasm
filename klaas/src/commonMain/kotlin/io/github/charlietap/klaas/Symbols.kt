package io.github.charlietap.klaas

public sealed class JvmType(
    public val descriptor: String,
    internal val slots: Int,
) {

    final override fun toString(): String {
        return descriptor
    }

    public companion object {
        public val Void: VoidType = VoidType()
        public val Boolean: PrimitiveType = PrimitiveType("Z", 1, 4)
        public val Char: PrimitiveType = PrimitiveType("C", 1, 5)
        public val Float: PrimitiveType = PrimitiveType("F", 1, 6)
        public val Double: PrimitiveType = PrimitiveType("D", 2, 7)
        public val Byte: PrimitiveType = PrimitiveType("B", 1, 8)
        public val Short: PrimitiveType = PrimitiveType("S", 1, 9)
        public val Int: PrimitiveType = PrimitiveType("I", 1, 10)
        public val Long: PrimitiveType = PrimitiveType("J", 2, 11)
        public val Object: ClassType = ClassType("Ljava/lang/Object;")
        public val String: ClassType = ClassType("Ljava/lang/String;")
    }
}

public class VoidType internal constructor() : JvmType("V", 0)

public sealed class ValueType(
    descriptor: String,
    slots: Int,
) : JvmType(descriptor, slots) {

    public fun array(): ArrayType {
        return ArrayType(this)
    }
}

public class PrimitiveType internal constructor(
    descriptor: String,
    slots: Int,
    internal val arrayCode: Int,
) : ValueType(descriptor, slots)

public sealed class ReferenceType(
    descriptor: String,
    public val internalName: String,
) : ValueType(descriptor, 1) {

    internal val hash: Int = internalName.hashCode() * 31 + 7

    final override fun equals(other: Any?): Boolean {
        return this === other || (other is ReferenceType && other.descriptor == descriptor)
    }

    final override fun hashCode(): Int {
        return hash
    }
}

public class ClassType(
    descriptor: String,
) : ReferenceType(descriptor, internalNameOf(descriptor))

public class ArrayType internal constructor(
    public val element: ValueType,
) : ReferenceType("[" + element.descriptor, "[" + element.descriptor)

public class JvmField(
    public val owner: ClassType,
    public val name: String,
    public val type: ValueType,
) {

    internal val hash: Int = (owner.hash * 31 + name.hashCode()) * 31 + type.descriptor.hashCode()

    override fun equals(other: Any?): Boolean {
        return this === other || (other is JvmField && other.hash == hash && other.owner == owner && other.name == name && other.type.descriptor == type.descriptor)
    }

    override fun hashCode(): Int {
        return hash
    }

    override fun toString(): String {
        return "$owner->$name:$type"
    }
}

public enum class MethodOwner {
    Class,
    Interface,
}

public class JvmMethod private constructor(
    public val owner: ReferenceType,
    public val name: String,
    public val descriptor: String,
    public val ownerKind: MethodOwner,
    internal val parameters: Array<out ValueType>,
    returns: JvmType,
) {

    public constructor(
        owner: ReferenceType,
        name: String,
        returns: JvmType,
        vararg parameters: ValueType,
    ) : this(owner, name, descriptorOf(returns, parameters), MethodOwner.Class, parameters, returns)

    internal val argumentSlots: Int = slotsOf(parameters)

    internal val returnSlots: Int = returns.slots

    internal val isConstructor: Boolean
        get() {
            return name == "<init>" && returnSlots == 0
        }

    internal val hash: Int = ((owner.hash * 31 + name.hashCode()) * 31 + descriptor.hashCode()) * 31 + ownerKind.ordinal

    override fun equals(other: Any?): Boolean {
        return this === other ||
            (other is JvmMethod && other.hash == hash && other.owner == owner && other.name == name && other.descriptor == descriptor && other.ownerKind == ownerKind)
    }

    override fun hashCode(): Int {
        return hash
    }

    override fun toString(): String {
        return "$owner->$name$descriptor"
    }

    public companion object {
        public fun of(
            owner: ReferenceType,
            name: String,
            descriptor: String,
            ownerKind: MethodOwner = MethodOwner.Class,
        ): JvmMethod {
            val parsed = parseMethodDescriptor(descriptor)
            return JvmMethod(owner, name, descriptor, ownerKind, parsed.parameters, parsed.returns)
        }

        public fun ofInterface(
            owner: ReferenceType,
            name: String,
            returns: JvmType,
            vararg parameters: ValueType,
        ): JvmMethod {
            return JvmMethod(owner, name, descriptorOf(returns, parameters), MethodOwner.Interface, parameters, returns)
        }
    }
}

private class ParsedMethodDescriptor(
    val parameters: Array<ValueType>,
    val returns: JvmType,
)

private fun internalNameOf(descriptor: String): String {
    require(descriptor.length >= 3 && descriptor[0] == 'L' && descriptor[descriptor.length - 1] == ';') { "Invalid class descriptor: $descriptor" }
    return descriptor.substring(1, descriptor.length - 1)
}

private fun descriptorOf(
    returns: JvmType,
    parameters: Array<out ValueType>,
): String {
    val builder = StringBuilder("(")
    for (parameter in parameters) {
        builder.append(parameter.descriptor)
    }
    return builder.append(')').append(returns.descriptor).toString()
}

private fun slotsOf(parameters: Array<out ValueType>): Int {
    var slots = 0
    for (parameter in parameters) {
        slots += parameter.slots
    }
    return slots
}

private fun parseMethodDescriptor(descriptor: String): ParsedMethodDescriptor {

    require(descriptor.startsWith('(')) { "Invalid method descriptor: $descriptor" }

    val parameters = ArrayList<ValueType>()
    var index = 1
    while (index < descriptor.length && descriptor[index] != ')') {
        val end = valueTypeEnd(descriptor, index)
        parameters.add(valueTypeOf(descriptor.substring(index, end)))
        index = end
    }
    require(index < descriptor.length) { "Invalid method descriptor: $descriptor" }

    val returnStart = index + 1
    val returnsVoid = returnStart == descriptor.length - 1 && descriptor[returnStart] == 'V'
    val returns = if (returnsVoid) {
        JvmType.Void
    } else {
        require(returnStart < descriptor.length && valueTypeEnd(descriptor, returnStart) == descriptor.length) { "Invalid method descriptor: $descriptor" }
        valueTypeOf(descriptor.substring(returnStart))
    }

    return ParsedMethodDescriptor(parameters.toTypedArray(), returns)
}

private fun valueTypeEnd(
    descriptor: String,
    start: Int,
): Int {

    var index = start
    while (index < descriptor.length && descriptor[index] == '[') {
        index++
    }
    require(index < descriptor.length) { "Invalid method descriptor: $descriptor" }

    return when (descriptor[index]) {
        'Z', 'C', 'F', 'D', 'B', 'S', 'I', 'J' -> index + 1
        'L' -> {
            val semicolon = descriptor.indexOf(';', index)
            require(semicolon > index + 1) { "Invalid method descriptor: $descriptor" }
            semicolon + 1
        }
        else -> throw IllegalArgumentException("Invalid method descriptor: $descriptor")
    }
}

private fun valueTypeOf(descriptor: String): ValueType {
    return when (descriptor[0]) {
        'Z' -> JvmType.Boolean
        'C' -> JvmType.Char
        'F' -> JvmType.Float
        'D' -> JvmType.Double
        'B' -> JvmType.Byte
        'S' -> JvmType.Short
        'I' -> JvmType.Int
        'J' -> JvmType.Long
        '[' -> ArrayType(valueTypeOf(descriptor.substring(1)))
        else -> ClassType(descriptor)
    }
}

package io.github.charlietap.klaas

public class ClassBuilder internal constructor(
    private val klaas: Klaas,
    private val generation: Int,
    private val type: ClassType,
    private val header: IntArray,
) {

    public val constantCount: Int
        get() {
            return klaas.constantCount(generation)
        }

    public val memberBytes: Int
        get() {
            return klaas.memberBytes(generation)
        }

    public fun addStaticField(
        field: JvmField,
        access: MemberAccess = MemberAccess.Public,
    ) {
        require(field.owner == type) { "Field $field does not belong to $type" }
        klaas.addField(generation, field, access.staticFlags)
    }

    public fun addInstanceField(
        field: JvmField,
        access: MemberAccess = MemberAccess.Public,
    ) {
        require(field.owner == type) { "Field $field does not belong to $type" }
        klaas.addField(generation, field, access.flags)
    }

    public fun addAbstractMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
    ) {
        require(method.owner == type) { "Method $method does not belong to $type" }
        requireAbstractAccess(method, access)
        requireOrdinaryName(method)
        klaas.declareMethod(generation, method, access.abstractFlags)
    }

    public fun addNativeMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
    ) {
        require(method.owner == type) { "Method $method does not belong to $type" }
        requireOrdinaryName(method)
        klaas.declareMethod(generation, method, access.nativeFlags)
    }

    public fun beginStaticMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
        maxCodeBytes: Int = MAX_CODE_BYTES,
    ): CodeEmitter {
        require(method.owner == type) { "Method $method does not belong to $type" }
        requireOrdinaryName(method)
        return klaas.beginMethod(generation, method, access.staticFlags, MethodKind.Static, maxCodeBytes)
    }

    public fun beginInstanceMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
        maxCodeBytes: Int = MAX_CODE_BYTES,
    ): CodeEmitter {
        require(method.owner == type) { "Method $method does not belong to $type" }
        requireOrdinaryName(method)
        return klaas.beginMethod(generation, method, access.flags, MethodKind.Instance, maxCodeBytes)
    }

    public fun beginConstructor(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
        maxCodeBytes: Int = MAX_CODE_BYTES,
    ): CodeEmitter {
        require(method.owner == type) { "Method $method does not belong to $type" }
        require(method.isConstructor) { "A constructor is named <init> and returns void: $method" }
        require(!access.isFinal) { "A constructor cannot be final: $method" }
        return klaas.beginMethod(generation, method, access.flags, MethodKind.Constructor, maxCodeBytes)
    }

    public fun beginStaticInitializer(maxCodeBytes: Int = MAX_CODE_BYTES): CodeEmitter {
        val method = JvmMethod(type, "<clinit>", JvmType.Void)
        return klaas.beginMethod(generation, method, MemberAccess.Package.staticFlags, MethodKind.Static, maxCodeBytes)
    }

    public fun add(fragment: ClassFragment) {
        klaas.addFragment(generation, fragment)
    }

    public fun finish(): ByteArray {
        return klaas.finish(generation, header)
    }

    public fun abort() {
        klaas.abort(generation)
    }
}

public class FragmentBuilder internal constructor(
    private val klaas: Klaas,
    private val generation: Int,
) {

    public fun addStaticField(
        field: JvmField,
        access: MemberAccess = MemberAccess.Public,
    ) {
        klaas.addField(generation, field, access.staticFlags)
    }

    public fun addInstanceField(
        field: JvmField,
        access: MemberAccess = MemberAccess.Public,
    ) {
        klaas.addField(generation, field, access.flags)
    }

    public fun addAbstractMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
    ) {
        requireAbstractAccess(method, access)
        requireOrdinaryName(method)
        klaas.declareMethod(generation, method, access.abstractFlags)
    }

    public fun addNativeMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
    ) {
        requireOrdinaryName(method)
        klaas.declareMethod(generation, method, access.nativeFlags)
    }

    public fun beginStaticMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
        maxCodeBytes: Int = MAX_CODE_BYTES,
    ): CodeEmitter {
        requireOrdinaryName(method)
        return klaas.beginMethod(generation, method, access.staticFlags, MethodKind.Static, maxCodeBytes)
    }

    public fun beginInstanceMethod(
        method: JvmMethod,
        access: MemberAccess = MemberAccess.Public,
        maxCodeBytes: Int = MAX_CODE_BYTES,
    ): CodeEmitter {
        requireOrdinaryName(method)
        return klaas.beginMethod(generation, method, access.flags, MethodKind.Instance, maxCodeBytes)
    }

    public fun add(fragment: ClassFragment) {
        klaas.addFragment(generation, fragment)
    }

    public fun detach(): ClassFragment {
        return klaas.detach(generation)
    }

    public fun abort() {
        klaas.abort(generation)
    }
}

private fun requireOrdinaryName(method: JvmMethod) {
    require(method.name != "<init>" && method.name != "<clinit>") { "$method is written with beginConstructor or beginStaticInitializer" }
}

private fun requireAbstractAccess(
    method: JvmMethod,
    access: MemberAccess,
) {
    require(!access.isPrivate && !access.isFinal) { "An abstract method cannot be private or final: $method" }
}

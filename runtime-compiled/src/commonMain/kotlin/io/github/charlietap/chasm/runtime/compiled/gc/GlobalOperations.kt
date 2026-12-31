package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.runtime.instance.GlobalInstance

internal class GlobalOperations(
    private val checks: ReferenceChecks,
) {

    fun readGlobal(global: GlobalInstance): Long {

        require(!global.type.isReference) { "the global holds a reference" }

        return global.value
    }

    fun writeGlobal(
        global: GlobalInstance,
        value: Long,
    ) {

        require(!global.type.isReference) { "the global holds a reference" }
        require(global.type.isMutable) { "the global is immutable" }

        global.value = value
    }

    fun readGlobalReference(global: ReferenceGlobal): Any? {
        return global.value
    }

    fun writeGlobalReference(
        global: ReferenceGlobal,
        value: Any?,
    ) {

        require(global.instance.type.isMutable) { "the global is immutable" }
        require(check(global).accepts(value)) { "the value does not match the global's type" }

        global.value = value
    }

    fun unsafeWriteGlobalReference(
        global: ReferenceGlobal,
        value: Any?,
    ) {
        global.value = value
    }

    private fun check(global: ReferenceGlobal): ReferenceCheck {
        return global.check ?: checks.check(global.instance.type).also { check -> global.check = check }
    }
}

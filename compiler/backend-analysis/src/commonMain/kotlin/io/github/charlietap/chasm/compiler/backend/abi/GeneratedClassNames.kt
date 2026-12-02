package io.github.charlietap.chasm.compiler.backend.abi

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.compiled.CHUNK_CLASS_PREFIX
import io.github.charlietap.chasm.runtime.compiled.CODE_CLASS_PREFIX

@InternalChasmApi
class GeneratedClassNames(
    private val entryPath: String,
) {

    fun module(): String {
        return "L$entryPath;"
    }

    fun code(batch: Int): String {
        return "L$entryPath\$$CODE_CLASS_PREFIX$batch;"
    }

    fun chunks(
        function: Int,
        group: Int,
    ): String {
        return "L$entryPath\$$CHUNK_CLASS_PREFIX$function\$$group;"
    }

    fun signature(index: Int): String {
        return "L$entryPath\$Sig$index;"
    }

    fun declare(index: Int): String {
        return "L$entryPath\$Declare$index;"
    }

    fun structs(group: Int): String {
        return "L$entryPath\$Structs$group;"
    }

    fun rootBinding(): String {
        return binding(ROOT_BINDING_PART)
    }

    fun binding(part: Int): String {
        return if (part == ROOT_BINDING_PART) "L$entryPath\$Binding;" else "L$entryPath\$BindingPart$part;"
    }

    fun constants(): String {
        return "L$entryPath\$Constants;"
    }

    companion object {
        const val ROOT_BINDING_PART = 0
    }
}

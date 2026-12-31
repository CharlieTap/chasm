package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.embedding.engine.Engine
import kotlin.jvm.JvmField

@InternalChasmApi
class Rtt(
    @JvmField val id: Int,
    @JvmField val engine: Engine,
    supertype: Rtt?,
) {

    @Volatile
    internal var description: TypeDescription? = null

    @JvmField
    @Volatile
    internal var structLayout: StructLayout? = null

    @JvmField
    @Volatile
    internal var arrayLayout: ArrayLayout? = null

    @JvmField
    val depth: Int = if (supertype == null) 0 else supertype.depth + 1

    @JvmField
    val supertypes: Array<Rtt> = Array(depth + 1) { index ->
        if (supertype != null && index < depth) supertype.supertypes[index] else this
    }

    val key: String
        get() = knownKey ?: findKey()

    val layout: StorageLayout?
        get() = knownLayout ?: findLayout()

    @Volatile
    private var knownKey: String? = null

    @Volatile
    private var knownLayout: StorageLayout? = null

    internal fun isSubTypeOf(other: Rtt): Boolean {
        return depth >= other.depth && supertypes[other.depth] === other
    }

    private fun findKey(): String {

        val key = checkNotNull(description) { "type $id belongs to no module" }.key.intern()
        knownKey = key

        return key
    }

    private fun findLayout(): StorageLayout? {

        val layout = description?.layout
        knownLayout = layout

        return layout
    }
}

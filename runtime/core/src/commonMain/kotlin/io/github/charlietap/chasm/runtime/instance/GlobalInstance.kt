package io.github.charlietap.chasm.runtime.instance

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.host.HostGlobal
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.jvm.JvmField

@InternalChasmApi
data class GlobalInstance(
    val type: TypeWord,
    @JvmField var value: Long,
) : HostGlobal {

    override var rawValue: Long
        get() = value
        set(value) {
            this.value = value
        }
}

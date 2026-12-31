package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.embedding.engine.Engine
import io.github.charlietap.chasm.type.table.RTT
import io.github.charlietap.chasm.type.table.Types

internal class RttTable {

    @Volatile
    private var rtts = arrayOfNulls<Rtt>(0)

    private var known = 0

    fun extend(
        types: Types,
        engine: Engine,
    ) {

        if (known == types.size) {
            return
        }

        val extended = if (types.size <= rtts.size) {
            rtts
        } else {
            rtts.copyOf(maxOf(types.size, rtts.size * 2))
        }

        for (id in known until types.size) {

            val superType = types.superType(id)
            val parent = if (superType == Types.NO_SUPER_TYPE) null else extended[superType]

            extended[id] = Rtt(id, engine, parent)
        }

        known = types.size
        rtts = extended
    }

    operator fun get(type: RTT): Rtt {
        return requireNotNull(rtts.getOrNull(type.value)) { "type ${type.value} is not a type of this store" }
    }

    fun isSubType(
        sub: RTT,
        sup: RTT,
    ): Boolean {
        return this[sub].isSubTypeOf(this[sup])
    }
}

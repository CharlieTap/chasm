package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.embedding.engine.Engine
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

        val extended = if (types.size <= rtts.size) rtts else rtts.copyOf(maxOf(types.size, rtts.size * 2))

        for (id in known until types.size) {
            val superType = types.superType(id)
            extended[id] = Rtt(id, engine, if (superType == Types.NO_SUPER_TYPE) null else extended[superType])
        }

        known = types.size
        rtts = extended
    }

    fun rtt(id: Int): Rtt {
        return requireNotNull(rtts.getOrNull(id)) { "type $id is not a type of this store" }
    }

    fun isSubType(
        sub: Int,
        sup: Int,
    ): Boolean {
        return rtt(sub).isSubTypeOf(rtt(sup))
    }
}

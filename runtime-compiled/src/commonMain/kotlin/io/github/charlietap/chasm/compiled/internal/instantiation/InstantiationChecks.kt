package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.runtime.error.InstantiationError
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.SharedStatus

internal class InstantiationChecks {

    fun check(
        store: Store,
        plan: InstantiationPlan,
    ): Result<Unit, ModuleTrapError> {

        val wide = plan.memories.any { memory -> memory.addressType == AddressType.I64 } ||
            plan.tables.any { table -> table.type.addressType == AddressType.I64 }
        if (wide) {
            return Err(InstantiationError.UnsupportedMemory64Module)
        }

        if (plan.memories.any { memory -> memory.shared == SharedStatus.Shared }) {
            return Err(InstantiationError.UnsupportedThreadsModule)
        }

        val memoryPages = store.memoryPageLimit
        if (memoryPages != null && plan.memories.any { memory -> memory.limits.min > memoryPages.toULong() }) {
            return Err(InstantiationError.MemoryLimitExceeded(memoryPages))
        }

        val tableElements = store.tableElementLimit
        if (tableElements != null && plan.tables.any { table -> table.type.limits.min > tableElements.toULong() }) {
            return Err(InstantiationError.TableLimitExceeded(tableElements))
        }

        return Ok(Unit)
    }
}

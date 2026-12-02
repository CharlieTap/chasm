package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.analysis.BoundsCheckStorage
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.redundantBoundsChecks

@InternalChasmApi
enum class BoundsCheck {
    Proven,
    ConstantAddress,
    Checked,
}

@InternalChasmApi
class MemoryAccessPlans internal constructor(
    private val checks: ByteArray,
) {

    fun check(position: Int): BoundsCheck {
        return if (checks.isEmpty()) BoundsCheck.Checked else BOUNDS_CHECKS[checks[position].toInt()]
    }
}

@InternalChasmApi
class MemoryAccessPlanner(
    private val spaces: ModuleIndexSpaces,
) {

    fun plan(
        function: CirFunction,
        table: InstructionTable,
        memory: MemoryMode,
        storage: BoundsCheckStorage,
    ): MemoryAccessPlans {

        if (memory == MemoryMode.Helper) {
            return NO_ACCESS_PLANS
        }

        val proven = function.redundantBoundsChecks(table, storage)
        val accesses = table.accesses
        val checks = ByteArray(function.instructions.size) { BoundsCheck.Checked.ordinal.toByte() }
        for (index in 0 until accesses.count) {
            val position = accesses.positions[index]
            val check = when {
                proven[position] -> BoundsCheck.Proven
                constantAddressFits(table, position) -> BoundsCheck.ConstantAddress
                else -> BoundsCheck.Checked
            }
            checks[position] = check.ordinal.toByte()
        }

        return MemoryAccessPlans(checks)
    }

    private fun constantAddressFits(
        table: InstructionTable,
        position: Int,
    ): Boolean {

        val access = table.forms.access(position) ?: return false
        val address = access.address as? Operand.Immediate ?: return false
        val end = (address.bits and UNSIGNED_MASK) + (access.offset.toLong() and UNSIGNED_MASK) + access.operation.width

        return end <= Int.MAX_VALUE && end <= spaces.memoryMinimumBytes(access.memory)
    }
}

private val BOUNDS_CHECKS = BoundsCheck.entries.toTypedArray()

private val NO_ACCESS_PLANS = MemoryAccessPlans(ByteArray(0))

private const val UNSIGNED_MASK = 0xFFFF_FFFFL

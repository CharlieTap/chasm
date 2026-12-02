package io.github.charlietap.chasm.compiler.backend.jvm.size

import org.objectweb.asm.tree.AbstractInsnNode

internal class EstimatedSize {

    var bytes = 0
        private set

    var dexUnits = 0
        private set

    fun add(
        bytes: Int,
        dexUnits: Int,
    ) {
        this.bytes += bytes
        this.dexUnits += dexUnits
    }

    fun add(instruction: AbstractInsnNode) {
        add(maximumLength(instruction), dexUnitsOf(instruction))
    }

    fun remove(instruction: AbstractInsnNode) {
        add(-maximumLength(instruction), -dexUnitsOf(instruction))
    }
}

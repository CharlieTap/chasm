package io.github.charlietap.chasm.decoder

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.module.DataSegment
import io.github.charlietap.chasm.ast.module.Local
import io.github.charlietap.chasm.ast.module.Module

/** Follows a module while [ParallelWasmModuleDecoder] decodes it. Implementations must not throw. */
@InternalChasmApi
sealed interface ModuleDecodeObserver {

    /**
     * Called once, before any body is observed, with the module as it stands ahead of the
     * code section: functions have their types but no bodies, and there are no data segments.
     * [dataCount] is the value of the data count section, when there is one.
     *
     * Returns whether to go on following the module.
     */
    fun prelude(module: Module, dataCount: UInt?): Boolean

    /**
     * Called once the sections after the code section have decoded, which may be while
     * bodies are still being observed on other threads.
     */
    fun remainder(dataSegments: List<DataSegment>)

    interface Bodies : ModuleDecodeObserver {

        /** Called by each thread that decodes bodies, for an observer of its own. */
        fun bodyObserver(): FunctionBodyObserver
    }

    interface LocatedBodies : ModuleDecodeObserver {

        /** Called by each thread that decodes bodies, for an observer of its own. */
        fun bodyObserver(): LocatedFunctionBodyObserver
    }
}

@InternalChasmApi
fun interface FunctionBodyObserver {

    fun body(
        bodyIndex: Int,
        locals: List<Local>,
        body: Expression,
    )
}

@InternalChasmApi
fun interface LocatedFunctionBodyObserver {

    fun body(
        bodyIndex: Int,
        locals: List<Local>,
        body: Expression,
        instructionOffsets: IntArray,
    )
}

package io.github.charlietap.chasm.embedding.internal

import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSourceLocator
import io.github.charlietap.chasm.embedding.diagnostic.InterpreterTrapSource
import io.github.charlietap.chasm.embedding.diagnostic.TrapSource
import io.github.charlietap.chasm.embedding.shapes.DecodedModule
import io.github.charlietap.chasm.runtime.instance.ModuleInstance

internal class InterpreterTrapSources(
    private val sourceLocator: TrapSourceLocator,
) : TrapSources {

    override fun trapSource(
        module: DecodedModule,
        instance: ModuleInstance,
    ): TrapSource? {
        return InterpreterTrapSource(instance, module, sourceLocator)
    }
}

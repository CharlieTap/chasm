package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests

internal fun untypedCallPlanner(
    module: Module,
    code: CirModule,
): CallPlanner {

    val spaces = ModuleIndexSpaces(module)
    val analysis = CallEffects(code, spaces, code.functions.map(FunctionSummarizer(spaces, ReferenceTests(module.definedTypes))::summarize))

    return CallPlanner(spaces, analysis, SignatureIds(IntArray(spaces.typeCount) { SignatureId.NONE }), elidesDeadRefresh = false)
}

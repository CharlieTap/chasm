package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.NoChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.target.UnitOutcomes
import io.github.charlietap.chasm.compiler.backend.target.UnitResult
import io.github.charlietap.chasm.compiler.backend.target.UnitWriter
import io.github.charlietap.chasm.compiler.backend.target.UnitWriters
import org.objectweb.asm.ClassTooLargeException

internal class ClassUnitWriters(
    private val context: ClassModuleContext,
    private val ledger: ShapeLedger,
) : UnitWriters<Nothing> {

    override fun create(): UnitWriter<Nothing> {
        return ClassUnitWriter(context, ShapingFunctionLowerer(NoChunkHelpers(), ledger))
    }
}

internal class ClassUnitWriter(
    private val context: ClassModuleContext,
    private val functionLowerer: FunctionLowerer,
) : UnitWriter<Nothing> {

    override val chunkGroups: ChunkGroupBuilder<Nothing>? = null

    private val planner = context.functionPlanner(FunctionWorkspace())

    override fun write(unit: CodeUnit): UnitResult<Nothing> {

        val facts = EmissionFacts(context.plan.binding.fieldCount)
        val outcomes = ArrayList<FunctionOutcome>()
        val classes = ArrayList<StagedClass>()

        return try {
            for (batch in unit.batches) {
                lowerBatch(batch, facts, outcomes, classes)
            }
            UnitResult.Written(UnitOutcomes(unit, outcomes, facts, StagedCode(generated = classes.map(StagedClass::internalName), classes = classes)))
        } catch (tooLarge: ClassTooLargeException) {
            UnitResult.TooLarge(unit, classTooLargeMessage(tooLarge))
        }
    }

    private fun lowerBatch(
        batch: Int,
        facts: EmissionFacts,
        outcomes: MutableList<FunctionOutcome>,
        classes: MutableList<StagedClass>,
    ) {

        val owner = context.names.code(batch)
        val methods = ArrayList<GeneratedMethod>()

        for (function in context.batches[batch]) {
            when (val result = functionLowerer.lower(context, planner, function, context.functionMethod(function.index))) {
                is FunctionResult.Rejected -> outcomes += FunctionOutcome.Rejected(result.reason)
                is FunctionResult.Lowered -> {
                    outcomes += result.outcome
                    result.methods.forEach { generated -> generated.boundFields.forEach(facts::use) }
                    result.methods.filter { generated -> generated.owner == null }.forEach { generated -> methods += generated }
                    result.methods.filter { generated -> generated.owner != null }.groupBy { generated -> generated.owner }.forEach { (chunks, nodes) ->
                        val name = checkNotNull(chunks)
                        classes += StagedClass(internalName(name), context.methodsClass(name, public = false, nodes))
                    }
                }
            }
        }

        classes += StagedClass(internalName(owner), context.methodsClass(owner, public = true, methods))
    }
}

internal fun classTooLargeMessage(tooLarge: ClassTooLargeException): String {
    return "generated class ${tooLarge.className} needs ${tooLarge.constantPoolCount} constants, more than the JVM's 65535"
}

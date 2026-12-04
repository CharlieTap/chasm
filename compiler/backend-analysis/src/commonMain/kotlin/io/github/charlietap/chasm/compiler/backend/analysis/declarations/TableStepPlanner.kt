package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiled.format.ElementRow
import io.github.charlietap.chasm.compiled.format.NULL_FUNCTION
import io.github.charlietap.chasm.compiled.format.TableStep
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.ElementSegmentDeclaration

internal class TableStepPlanner(
    private val values: ValueSourcePlanner,
    private val referenced: ReferencedSegments,
) {

    private val rows = ArrayList<ElementRow>()
    private val steps = ArrayList<TableStep>()

    fun plan(segments: List<ElementSegmentDeclaration>): TablePlan {

        segments.forEachIndexed { index, segment ->
            val functions = functions(segment)
            if (functions == null || referenced.referencesElement(index)) {
                elementInstanceSteps(index, segment)
            } else {
                fillFunctionsStep(segment, functions)
            }
        }

        return TablePlan(steps, rows)
    }

    private fun elementInstanceSteps(
        index: Int,
        segment: ElementSegmentDeclaration,
    ) {

        rows += ElementRow(index, segment.type, segment.initExpressions.map { expression -> values.source(expression) })
        val ordinal = rows.lastIndex

        when (val mode = segment.mode) {
            is ElementSegmentDeclaration.Mode.Active -> {
                steps += TableStep.CopyElement(mode.tableIndex.idx.toInt(), values.source(mode.offsetExpr), ordinal)
            }
            ElementSegmentDeclaration.Mode.Declarative -> {
                steps += TableStep.DropElement(ordinal)
            }
            ElementSegmentDeclaration.Mode.Passive -> Unit
        }
    }

    private fun fillFunctionsStep(
        segment: ElementSegmentDeclaration,
        functions: IntArray,
    ) {

        val mode = segment.mode as? ElementSegmentDeclaration.Mode.Active ?: return

        steps += TableStep.FillFunctions(mode.tableIndex.idx.toInt(), values.source(mode.offsetExpr), functions)
    }

    private fun functions(segment: ElementSegmentDeclaration): IntArray? {

        val functions = IntArray(segment.initExpressions.size)

        segment.initExpressions.forEachIndexed { position, expression ->
            functions[position] = when (val singleInstruction = expression.instructions.singleOrNull()) {
                is ConstantInstruction.RefFunc -> singleInstruction.funcIdx.idx.toInt()
                is ConstantInstruction.RefNull -> NULL_FUNCTION
                else -> return null
            }
        }

        return functions
    }
}

internal class TablePlan(
    val steps: List<TableStep>,
    val rows: List<ElementRow>,
)

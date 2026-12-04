package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiled.format.DefinedTypeIndices
import io.github.charlietap.chasm.compiled.format.ElementRow
import io.github.charlietap.chasm.compiled.format.HeapTypeEncoder
import io.github.charlietap.chasm.compiled.format.TableStep
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionCensus
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.ElementSegmentDeclaration
import io.github.charlietap.chasm.fixture.ast.module.elementSegment
import io.github.charlietap.chasm.fixture.ast.module.functionIndex
import io.github.charlietap.chasm.fixture.ast.module.globalIndex
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.ast.module.tableIndex
import io.github.charlietap.chasm.fixture.ast.module.typeIndex
import io.github.charlietap.chasm.fixture.executor.instantiator.constantExpression
import io.github.charlietap.chasm.fixture.executor.instantiator.elementSegmentDeclaration
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.type.AbstractHeapType
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TableStepPlannerTest {

    @Test
    fun `an active segment of ref func items that nothing refers to is a function fill`() {

        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(1u))), constantExpression(ConstantInstruction.RefFunc(functionIndex(2u)))),
                    ElementSegmentDeclaration.Mode.Active(tableIndex(0u), constantExpression(ConstantInstruction.I32Const(3))),
                ),
            ),
        )
        val step = assertIs<TableStep.FillFunctions>(plan.steps.single())

        assertEquals(0, step.table)
        assertEquals(ValueSource.Bits(3L), step.offset)
        assertContentEquals(intArrayOf(1, 2), step.functions)
        assertEquals(emptyList(), plan.rows)
    }

    @Test
    fun `a ref null item is -1`() {

        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(1u))), constantExpression(ConstantInstruction.RefNull(AbstractHeapType.Func))),
                    ElementSegmentDeclaration.Mode.Active(tableIndex(0u), constantExpression(ConstantInstruction.I32Const(0))),
                ),
            ),
        )
        val step = assertIs<TableStep.FillFunctions>(plan.steps.single())

        assertContentEquals(intArrayOf(1, -1), step.functions)
    }

    @Test
    fun `a referenced active segment is a row plus a copy`() {

        val module = module(elementSegments = listOf(elementSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Element(0)))
        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(binding, used, ConstantExpressions(module)),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(1u)))),
                    ElementSegmentDeclaration.Mode.Active(tableIndex(0u), constantExpression(ConstantInstruction.I32Const(3))),
                ),
            ),
        )

        assertEquals(listOf(ElementRow(0, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(1)))), plan.rows)
        assertEquals(listOf(TableStep.CopyElement(0, ValueSource.Bits(3L), 0)), plan.steps)
    }

    @Test
    fun `an active segment with a global get item is a row plus a copy`() {

        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 1), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.GlobalGet(globalIndex(0u)))),
                    ElementSegmentDeclaration.Mode.Active(tableIndex(0u), constantExpression(ConstantInstruction.I32Const(3))),
                ),
            ),
        )

        assertEquals(listOf(ElementRow(0, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Global(0)))), plan.rows)
        assertEquals(listOf(TableStep.CopyElement(0, ValueSource.Bits(3L), 0)), plan.steps)
    }

    @Test
    fun `a passive segment of ref func items that nothing refers to emits nothing`() {

        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(1u)))),
                    ElementSegmentDeclaration.Mode.Passive,
                ),
            ),
        )

        assertEquals(emptyList(), plan.steps)
        assertEquals(emptyList(), plan.rows)
    }

    @Test
    fun `a passive segment with a struct new item that nothing refers to still gets a row`() {

        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Struct),
                    listOf(constantExpression(ConstantInstruction.StructNew(typeIndex(0u)))),
                    ElementSegmentDeclaration.Mode.Passive,
                ),
            ),
        )

        assertEquals(listOf(ElementRow(0, refNullReferenceType(AbstractHeapType.Struct), listOf(ValueSource.Program(0)))), plan.rows)
        assertEquals(emptyList(), plan.steps)
    }

    @Test
    fun `a referenced declarative segment is a row plus a drop`() {

        val module = module(elementSegments = listOf(elementSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Element(0)))
        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(binding, used, ConstantExpressions(module)),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(1u)))),
                    ElementSegmentDeclaration.Mode.Declarative,
                ),
            ),
        )

        assertEquals(listOf(ElementRow(0, refNullReferenceType(AbstractHeapType.Func), listOf(ValueSource.Function(1)))), plan.rows)
        assertEquals(listOf(TableStep.DropElement(0)), plan.steps)
    }

    @Test
    fun `a declarative segment that nothing refers to emits nothing`() {

        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(1u)))),
                    ElementSegmentDeclaration.Mode.Declarative,
                ),
            ),
        )

        assertEquals(emptyList(), plan.steps)
        assertEquals(emptyList(), plan.rows)
    }

    @Test
    fun `steps keep module order across a declarative, an active and another declarative segment`() {

        val module = module(elementSegments = listOf(elementSegment(), elementSegment(), elementSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Element(0)))
        used.use(binding.field(Resource.Element(1)))
        used.use(binding.field(Resource.Element(2)))
        val planner = TableStepPlanner(
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            ReferencedSegments(binding, used, ConstantExpressions(module)),
        )

        val plan = planner.plan(
            listOf(
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(1u)))),
                    ElementSegmentDeclaration.Mode.Declarative,
                ),
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(2u)))),
                    ElementSegmentDeclaration.Mode.Active(tableIndex(0u), constantExpression(ConstantInstruction.I32Const(0))),
                ),
                elementSegmentDeclaration(
                    refNullReferenceType(AbstractHeapType.Func),
                    listOf(constantExpression(ConstantInstruction.RefFunc(functionIndex(3u)))),
                    ElementSegmentDeclaration.Mode.Declarative,
                ),
            ),
        )

        assertEquals(
            listOf(
                TableStep.DropElement(0),
                TableStep.CopyElement(0, ValueSource.Bits(0L), 1),
                TableStep.DropElement(2),
            ),
            plan.steps,
        )
    }
}

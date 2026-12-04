package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiled.format.DataRow
import io.github.charlietap.chasm.compiled.format.DefinedTypeIndices
import io.github.charlietap.chasm.compiled.format.HeapTypeEncoder
import io.github.charlietap.chasm.compiled.format.MemoryStep
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionCensus
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.DataSegmentDeclaration
import io.github.charlietap.chasm.fixture.ast.module.dataSegment
import io.github.charlietap.chasm.fixture.ast.module.globalIndex
import io.github.charlietap.chasm.fixture.ast.module.memoryIndex
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.executor.instantiator.constantExpression
import io.github.charlietap.chasm.fixture.executor.instantiator.dataSegmentDeclaration
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class MemoryStepPlannerTest {

    @Test
    fun `two adjacent segments become one copy`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2, 3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(5, 6), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(4)))),
            ),
        )

        assertEquals(listOf(MemoryStep(0, ValueSource.Bits(0L), 0L, 6, 0, 0)), plan.steps)
        assertContentEquals(byteArrayOf(1, 2, 3, 4, 5, 6), payload.toByteArray())
    }

    @Test
    fun `a gap of 64 zero bytes is filled`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(65)))),
            ),
        )

        assertEquals(listOf(MemoryStep(0, ValueSource.Bits(0L), 0L, 66, 0, 0)), plan.steps)
        assertContentEquals(byteArrayOf(1) + ByteArray(64) + byteArrayOf(2), payload.toByteArray())
    }

    @Test
    fun `a gap of 65 bytes starts a second copy`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(66)))),
            ),
        )

        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(0L), 0L, 1, 0, 0),
                MemoryStep(0, ValueSource.Bits(66L), 1L, 1, 0, 0),
            ),
            plan.steps,
        )
        assertContentEquals(byteArrayOf(1, 2), payload.toByteArray())
    }

    @Test
    fun `an overlapping later segment becomes a later copy`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2, 3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(5, 6), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(2)))),
            ),
        )

        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(0L), 0L, 4, 0, 0),
                MemoryStep(0, ValueSource.Bits(2L), 4L, 2, 0, 0),
            ),
            plan.steps,
        )
    }

    @Test
    fun `a segment below an earlier chunk does not fill a gap over it`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(ByteArray(100) { 1 }, DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(100)))),
                dataSegmentDeclaration(ByteArray(10) { 2 }, DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(ByteArray(10) { 3 }, DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(50)))),
                dataSegmentDeclaration(ByteArray(10) { 4 }, DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(110)))),
            ),
        )

        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(100L), 0L, 100, 0, 0),
                MemoryStep(0, ValueSource.Bits(0L), 100L, 10, 0, 0),
                MemoryStep(0, ValueSource.Bits(50L), 110L, 10, 0, 0),
                MemoryStep(0, ValueSource.Bits(110L), 120L, 10, 0, 0),
            ),
            plan.steps,
        )
        assertContentEquals(ByteArray(100) { 1 } + ByteArray(10) { 2 } + ByteArray(10) { 3 } + ByteArray(10) { 4 }, payload.toByteArray())
    }

    @Test
    fun `a segment into a second defined memory closes the chunk of the first`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u)), memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(1u), constantExpression(ConstantInstruction.I32Const(2)))),
            ),
        )

        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(0L), 0L, 2, 0, 0),
                MemoryStep(1, ValueSource.Bits(2L), 2L, 2, 0, 0),
            ),
            plan.steps,
        )
    }

    @Test
    fun `a segment with an imported global offset is its own step and stops gap filling for that memory afterwards`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 1), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.GlobalGet(globalIndex(0u))))),
                dataSegmentDeclaration(byteArrayOf(3), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(10)))),
                dataSegmentDeclaration(byteArrayOf(4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(20)))),
            ),
        )

        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(0L), 0L, 1, 0, 0),
                MemoryStep(0, ValueSource.Global(0), 1L, 1, 0, 0),
                MemoryStep(0, ValueSource.Bits(10L), 2L, 1, 0, 0),
                MemoryStep(0, ValueSource.Bits(20L), 3L, 1, 0, 0),
            ),
            plan.steps,
        )
    }

    @Test
    fun `a segment into an imported memory is its own step`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            1,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(2)))),
            ),
        )

        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(0L), 0L, 2, 0, 0),
                MemoryStep(0, ValueSource.Bits(2L), 2L, 2, 0, 0),
            ),
            plan.steps,
        )
    }

    @Test
    fun `a segment ending past the initial size is its own step`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(65_533)))),
                dataSegmentDeclaration(byteArrayOf(3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(65_535)))),
            ),
        )

        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(65_533L), 0L, 2, 0, 0),
                MemoryStep(0, ValueSource.Bits(65_535L), 2L, 2, 0, 0),
            ),
            plan.steps,
        )
    }

    @Test
    fun `an empty in bounds segment emits no step`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(8)))),
            ),
        )

        assertEquals(emptyList(), plan.steps)
    }

    @Test
    fun `an empty segment past the end keeps its step`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(65_537)))),
            ),
        )

        assertEquals(listOf(MemoryStep(0, ValueSource.Bits(65_537L), 0L, 0, 0, 0)), plan.steps)
    }

    @Test
    fun `a referenced active segment's row points at its bytes inside the merged copy`() {

        val module = module(dataSegments = listOf(dataSegment(), dataSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Data(1)))
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            ReferencedSegments(binding, used, ConstantExpressions(module)),
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(4)))),
            ),
        )

        assertEquals(listOf(DataRow(1, 4L, 2)), plan.rows)
        assertEquals(listOf(MemoryStep(0, ValueSource.Bits(0L), 0L, 6, 0, 1)), plan.steps)
        assertContentEquals(byteArrayOf(1, 2, 0, 0, 3, 4), payload.toByteArray())
    }

    @Test
    fun `a merged copy lists exactly the referenced rows it covers`() {

        val module = module(dataSegments = listOf(dataSegment(), dataSegment(), dataSegment(), dataSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Data(0)))
        used.use(binding.field(Resource.Data(2)))
        used.use(binding.field(Resource.Data(3)))
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            ReferencedSegments(binding, used, ConstantExpressions(module)),
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(2)))),
                dataSegmentDeclaration(byteArrayOf(5, 6), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(4)))),
                dataSegmentDeclaration(byteArrayOf(7, 8), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(1_000)))),
            ),
        )

        assertEquals(listOf(DataRow(0, 0L, 2), DataRow(2, 4L, 2), DataRow(3, 6L, 2)), plan.rows)
        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(0L), 0L, 6, 0, 2),
                MemoryStep(0, ValueSource.Bits(1_000L), 6L, 2, 2, 1),
            ),
            plan.steps,
        )
    }

    @Test
    fun `a copy of its own lists its one referenced row, or none`() {

        val module = module(dataSegments = listOf(dataSegment(), dataSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Data(0)))
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 1), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            ReferencedSegments(binding, used, ConstantExpressions(module)),
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.GlobalGet(globalIndex(0u))))),
                dataSegmentDeclaration(byteArrayOf(3, 4), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.GlobalGet(globalIndex(0u))))),
            ),
        )

        assertEquals(listOf(DataRow(0, 0L, 2)), plan.rows)
        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Global(0), 0L, 2, 0, 1),
                MemoryStep(0, ValueSource.Global(0), 2L, 2, 1, 0),
            ),
            plan.steps,
        )
    }

    @Test
    fun `a referenced passive segment between two adjacent active segments splits them into two copies and is in neither range`() {

        val module = module(dataSegments = listOf(dataSegment(), dataSegment(), dataSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Data(1)))
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            ReferencedSegments(binding, used, ConstantExpressions(module)),
        )

        val plan = planner.plan(
            listOf(
                dataSegmentDeclaration(byteArrayOf(1, 2), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(0)))),
                dataSegmentDeclaration(byteArrayOf(3, 4, 5), DataSegmentDeclaration.Mode.Passive),
                dataSegmentDeclaration(byteArrayOf(6, 7), DataSegmentDeclaration.Mode.Active(memoryIndex(0u), constantExpression(ConstantInstruction.I32Const(2)))),
            ),
        )

        assertEquals(listOf(DataRow(1, 2L, 3)), plan.rows)
        assertEquals(
            listOf(
                MemoryStep(0, ValueSource.Bits(0L), 0L, 2, 0, 0),
                MemoryStep(0, ValueSource.Bits(2L), 5L, 2, 1, 0),
            ),
            plan.steps,
        )
    }

    @Test
    fun `a passive segment nothing refers to writes no bytes`() {

        val referenced = ReferencedSegments(
            BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
            UsedBindings(0),
            ConstantExpressions(module()),
        )
        val payload = PayloadWriter()
        val planner = MemoryStepPlanner(
            listOf(memoryType(i32AddressType(), limits(1u))),
            0,
            ValueSourcePlanner(NumberFolder(emptyList(), 0), ProgramPool(HeapTypeEncoder(DefinedTypeIndices(emptyList())))),
            payload,
            referenced,
        )

        val plan = planner.plan(listOf(dataSegmentDeclaration(byteArrayOf(1, 2, 3), DataSegmentDeclaration.Mode.Passive)))

        assertEquals(emptyList(), plan.steps)
        assertEquals(emptyList(), plan.rows)
        assertContentEquals(byteArrayOf(), payload.toByteArray())
    }
}

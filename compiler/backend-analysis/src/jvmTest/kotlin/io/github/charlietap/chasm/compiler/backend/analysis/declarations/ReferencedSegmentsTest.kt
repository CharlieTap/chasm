package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionCensus
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import io.github.charlietap.chasm.fixture.ast.instruction.expression
import io.github.charlietap.chasm.fixture.ast.instruction.structNewInstruction
import io.github.charlietap.chasm.fixture.ast.module.dataSegment
import io.github.charlietap.chasm.fixture.ast.module.elementSegment
import io.github.charlietap.chasm.fixture.ast.module.module
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReferencedSegmentsTest {

    @Test
    fun `a segment a used binding names is referenced`() {

        val module = module(elementSegments = listOf(elementSegment(), elementSegment()), dataSegments = listOf(dataSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))
        val used = UsedBindings(binding.fieldCount)
        used.use(binding.field(Resource.Element(0)))
        used.use(binding.field(Resource.ReferenceSegment(1)))
        used.use(binding.field(Resource.Data(0)))

        val referenced = ReferencedSegments(binding, used, ConstantExpressions(module))

        assertTrue(referenced.referencesElement(0))
        assertTrue(referenced.referencesElement(1))
        assertTrue(referenced.referencesData(0))
    }

    @Test
    fun `a segment only the constants class fills is referenced`() {

        val module = module(elementSegments = listOf(elementSegment(initExpressions = listOf(expression(listOf(structNewInstruction()))))))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))

        val referenced = ReferencedSegments(binding, UsedBindings(binding.fieldCount), ConstantExpressions(module))

        assertTrue(referenced.referencesElement(0))
    }

    @Test
    fun `a segment neither names is not referenced`() {

        val module = module(elementSegments = listOf(elementSegment()), dataSegments = listOf(dataSegment()))
        val binding = BindingPlan(ModuleIndexSpaces(module), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200))

        val referenced = ReferencedSegments(binding, UsedBindings(binding.fieldCount), ConstantExpressions(module))

        assertFalse(referenced.referencesElement(0))
        assertFalse(referenced.referencesData(0))
    }
}

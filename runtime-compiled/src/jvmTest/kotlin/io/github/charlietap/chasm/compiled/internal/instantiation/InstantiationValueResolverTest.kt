package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.compiled.format.GlobalSection
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.compiled.internal.ModuleInterface
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.ModuleTypeResolver
import io.github.charlietap.chasm.executor.instantiator.ConstantExpressionEvaluator
import io.github.charlietap.chasm.fixture.runtime.instance.functionAddress
import io.github.charlietap.chasm.fixture.runtime.instance.globalAddress
import io.github.charlietap.chasm.fixture.runtime.instance.globalInstance
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.runtime.type.RuntimeTypeMap
import kotlin.test.Test
import kotlin.test.assertEquals

class InstantiationValueResolverTest {

    @Test
    fun `bits resolve to themselves`() {

        val store = store()
        val instance = moduleInstance()
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = ModuleTypeResolver(emptyList(), intArrayOf()),
        )

        val resolved = InstantiationValueResolver(::ConstantExpressionEvaluator).resolve(scope, ValueSource.Bits(-7L))

        assertEquals(Ok(-7L), resolved)
    }

    @Test
    fun `a function source equals the evaluator on ref func`() {

        val store = store()
        val instance = moduleInstance(functionAddresses = mutableListOf(functionAddress(4), functionAddress(9)))
        val types = ModuleTypeResolver(emptyList(), intArrayOf())
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = types,
        )

        val resolved = InstantiationValueResolver(::ConstantExpressionEvaluator).resolve(scope, ValueSource.Function(1))

        val expected = ConstantExpressionEvaluator(
            store,
            instance,
            types,
            ConstantExpression(listOf(ConstantInstruction.RefFunc(Index.FunctionIndex(1u)))),
        )
        assertEquals(expected, resolved)
    }

    @Test
    fun `a global source equals the evaluator on global get`() {

        val store = store(globals = mutableListOf(globalInstance(globalType(i64ValueType()), 3L), globalInstance(globalType(i64ValueType()), 77L)))
        val instance = moduleInstance(globalAddresses = mutableListOf(globalAddress(1), globalAddress(0)))
        val types = ModuleTypeResolver(emptyList(), intArrayOf())
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = emptyList(),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = types,
        )

        val resolved = InstantiationValueResolver(::ConstantExpressionEvaluator).resolve(scope, ValueSource.Global(0))

        val expected = ConstantExpressionEvaluator(
            store,
            instance,
            types,
            ConstantExpression(listOf(ConstantInstruction.GlobalGet(Index.GlobalIndex(0u)))),
        )
        assertEquals(expected, resolved)
        assertEquals(Ok(77L), resolved)
    }

    @Test
    fun `a program runs the evaluator`() {

        val store = store()
        val instance = moduleInstance()
        val types = ModuleTypeResolver(emptyList(), intArrayOf())
        val program = ConstantExpression(listOf(ConstantInstruction.I64Const(5L), ConstantInstruction.I64Const(6L), ConstantInstruction.I64Add))
        val scope = InstantiationScope(
            config = RuntimeConfig(),
            store = store,
            instance = instance,
            runtimeTypes = RuntimeTypeMap.Empty,
            declared = ModuleInterface(TypeSection(emptyList(), emptyList()), emptyList(), emptyList()),
            plan = InstantiationPlan(
                functionTypes = intArrayOf(),
                definedFunctionCount = 0,
                startFunction = null,
                tables = emptyList(),
                memories = emptyList(),
                tags = intArrayOf(),
                globals = GlobalSection(emptyList(), emptyList()),
                elements = emptyList(),
                data = emptyList(),
                tableSteps = emptyList(),
                memorySteps = emptyList(),
                programs = listOf(ConstantExpression(listOf(ConstantInstruction.I32Const(1))), program),
                elementSegments = intArrayOf(),
                dataSegments = intArrayOf(),
                payloadStart = 0L,
            ),
            types = types,
        )
        val evaluated = ArrayList<ConstantExpression>()

        val resolved = InstantiationValueResolver { evaluatedStore, evaluatedInstance, evaluatedTypes, expression ->
            evaluated += expression
            ConstantExpressionEvaluator(evaluatedStore, evaluatedInstance, evaluatedTypes, expression)
        }.resolve(scope, ValueSource.Program(1))

        assertEquals(listOf(program), evaluated)
        assertEquals(Ok(11L), resolved)
    }
}

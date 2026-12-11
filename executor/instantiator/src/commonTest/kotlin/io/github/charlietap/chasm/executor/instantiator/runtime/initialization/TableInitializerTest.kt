package io.github.charlietap.chasm.executor.instantiator.runtime.initialization

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.ElementSegmentDeclaration
import io.github.charlietap.chasm.executor.instantiator.ConstantExpressionEvaluator
import io.github.charlietap.chasm.executor.instantiator.initialization.TableInitializer
import io.github.charlietap.chasm.fixture.ast.module.tableIndex
import io.github.charlietap.chasm.fixture.config.runtimeConfig
import io.github.charlietap.chasm.fixture.executor.instantiator.constantExpression
import io.github.charlietap.chasm.fixture.executor.instantiator.elementSegmentDeclaration
import io.github.charlietap.chasm.fixture.executor.instantiator.instantiationContext
import io.github.charlietap.chasm.fixture.executor.instantiator.moduleDeclarations
import io.github.charlietap.chasm.fixture.runtime.instance.elementAddress
import io.github.charlietap.chasm.fixture.runtime.instance.elementInstance
import io.github.charlietap.chasm.fixture.runtime.instance.moduleInstance
import io.github.charlietap.chasm.fixture.runtime.instance.tableAddress
import io.github.charlietap.chasm.fixture.runtime.instance.tableInstance
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.runtime.error.InvocationError
import kotlin.test.Test
import kotlin.test.assertEquals

class TableInitializerTest {

    @Test
    fun `can initialize a table on a module instance`() {

        val activeOffsetExpression = constantExpression(ConstantInstruction.I32Const(117))
        val activeSegment = elementSegmentDeclaration(
            mode = ElementSegmentDeclaration.Mode.Active(
                tableIndex = tableIndex(0u),
                offsetExpr = activeOffsetExpression,
            ),
        )
        val declarativeSegment = elementSegmentDeclaration(
            mode = ElementSegmentDeclaration.Mode.Declarative,
        )

        val config = runtimeConfig()
        val tableInst = tableInstance(elements = LongArray(256))
        val activeElemInst = elementInstance()
        val declarativeElemInst = elementInstance()
        val store = store(
            tables = mutableListOf(tableInst),
            elements = mutableListOf(activeElemInst, declarativeElemInst),
        )
        val module = moduleDeclarations(
            elementSegments = listOf(activeSegment, declarativeSegment),
        )
        val instance = moduleInstance(
            tableAddresses = mutableListOf(tableAddress(0)),
            elemAddresses = mutableListOf(elementAddress(0), elementAddress(1)),
        )
        val context = instantiationContext(
            store = store,
            module = module,
            config = config,
            instance = instance,
        )

        val constantExpressionEvaluator: ConstantExpressionEvaluator = { _store, _instance, _, _expression ->
            assertEquals(store, _store)
            assertEquals(instance, _instance)
            assertEquals(activeOffsetExpression, _expression)

            Ok(117L)
        }

        val actual = TableInitializer(
            context = context,
            instance = instance,
            constantExpressionEvaluator = constantExpressionEvaluator,
        )

        assertEquals(Ok(Unit), actual)
    }

    @Test
    fun `a declarative segment before a failing active segment is dropped and one after it is kept`() {

        val before = elementSegmentDeclaration(
            mode = ElementSegmentDeclaration.Mode.Declarative,
        )
        val failing = elementSegmentDeclaration(
            initExpressions = listOf(constantExpression(), constantExpression()),
            mode = ElementSegmentDeclaration.Mode.Active(
                tableIndex = tableIndex(0u),
                offsetExpr = constantExpression(ConstantInstruction.I32Const(3)),
            ),
        )
        val after = elementSegmentDeclaration(
            mode = ElementSegmentDeclaration.Mode.Declarative,
        )

        val beforeInstance = elementInstance(elements = longArrayOf(1L))
        val failingInstance = elementInstance(elements = longArrayOf(1L, 2L))
        val afterInstance = elementInstance(elements = longArrayOf(1L))
        val store = store(
            tables = mutableListOf(tableInstance(elements = LongArray(4))),
            elements = mutableListOf(beforeInstance, failingInstance, afterInstance),
        )
        val instance = moduleInstance(
            tableAddresses = mutableListOf(tableAddress(0)),
            elemAddresses = mutableListOf(elementAddress(0), elementAddress(1), elementAddress(2)),
        )
        val context = instantiationContext(
            store = store,
            module = moduleDeclarations(elementSegments = listOf(before, failing, after)),
            config = runtimeConfig(),
            instance = instance,
        )

        val constantExpressionEvaluator: ConstantExpressionEvaluator = { _, _, _, _ ->
            Ok(3L)
        }

        val actual = TableInitializer(
            context = context,
            instance = instance,
            constantExpressionEvaluator = constantExpressionEvaluator,
        )

        assertEquals(Err(InvocationError.TableOperationOutOfBounds), actual)
        assertEquals(0, beforeInstance.elements.size)
        assertEquals(2, failingInstance.elements.size)
        assertEquals(1, afterInstance.elements.size)
    }

    @Test
    fun `a passive segment keeps its elements`() {

        val passiveInstance = elementInstance(elements = longArrayOf(1L))
        val store = store(
            elements = mutableListOf(passiveInstance),
        )
        val instance = moduleInstance(
            elemAddresses = mutableListOf(elementAddress(0)),
        )
        val context = instantiationContext(
            store = store,
            module = moduleDeclarations(
                elementSegments = listOf(elementSegmentDeclaration(mode = ElementSegmentDeclaration.Mode.Passive)),
            ),
            config = runtimeConfig(),
            instance = instance,
        )

        val constantExpressionEvaluator: ConstantExpressionEvaluator = { _, _, _, _ ->
            Ok(0L)
        }

        val actual = TableInitializer(
            context = context,
            instance = instance,
            constantExpressionEvaluator = constantExpressionEvaluator,
        )

        assertEquals(Ok(Unit), actual)
        assertEquals(1, passiveInstance.elements.size)
    }
}

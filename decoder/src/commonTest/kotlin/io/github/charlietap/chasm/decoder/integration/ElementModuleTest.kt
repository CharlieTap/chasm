package io.github.charlietap.chasm.decoder.integration

import com.github.michaelbull.result.Ok
import com.goncalossilva.resources.Resource
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.instruction.NumericInstruction
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.module.ElementSegment
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.Version
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.fake.decoder.FakeSourceReader
import io.github.charlietap.chasm.fixture.ast.instruction.expression
import io.github.charlietap.chasm.fixture.ast.module.function
import io.github.charlietap.chasm.fixture.ast.module.functionIndex
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.ast.module.table
import io.github.charlietap.chasm.fixture.ast.module.tableIndex
import io.github.charlietap.chasm.fixture.ast.module.typeIndex
import io.github.charlietap.chasm.fixture.config.moduleConfig
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionCompositeType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.canonicalTableType
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.table.TypeCode
import kotlin.test.Test
import kotlin.test.assertEquals

class ElementModuleTest {

    @Test
    fun `can decode an element module section`() {

        val byteStream = Resource("element.wasm").readBytes()

        val config = moduleConfig()
        val reader = FakeSourceReader(byteStream)

        val expectedFunctionType = FunctionType(
            params = resultType(emptyList()),
            results = resultType(emptyList()),
        )
        val expectedRecursiveType = recursiveType(
            subTypes = listOf(
                finalSubType(emptyList(), functionCompositeType(expectedFunctionType)),
            ),
        )
        val expectedFunction = function(
            idx = functionIndex(0u),
            typeIndex = typeIndex(0u),
            locals = emptyList(),
            body = expression(emptyList()),
        )

        val table = table(
            idx = tableIndex(0u),
            type = canonicalTableType(i32AddressType(), abstractTypeWord(TypeCode.FUNC, nullable = true), Limits(1u)),
            initExpression = expression(listOf(ReferenceInstruction.RefNull(abstractTypeWord(TypeCode.FUNC, nullable = true)))),
        )

        val elementSegment = ElementSegment(
            idx = Index.ElementIndex(0u),
            type = abstractTypeWord(),
            initExpressions = listOf(Expression(ReferenceInstruction.RefFunc(Index.FunctionIndex(0u)))),
            mode = ElementSegment.Mode.Active(
                tableIndex = Index.TableIndex(0u),
                offsetExpr = Expression(listOf(NumericInstruction.I32Const(0))),
            ),
        )

        val expected = Ok(
            module(
                version = Version.One,
                types = moduleTypes(listOf(expectedRecursiveType)),
                functions = listOf(expectedFunction),
                tables = listOf(table),
                elementSegments = listOf(elementSegment),
            ),
        )

        val actual = WasmModuleDecoder(
            config = config,
            source = reader,
        )

        assertEquals(expected, actual)
    }
}

package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.compiled.format.GlobalRow
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionCensus
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttKeys
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.GlobalDeclaration
import io.github.charlietap.chasm.declarations.TableDeclaration
import io.github.charlietap.chasm.fixture.ast.module.export
import io.github.charlietap.chasm.fixture.ast.module.functionExportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.functionImportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.functionIndex
import io.github.charlietap.chasm.fixture.ast.module.globalExportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.globalImportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.globalIndex
import io.github.charlietap.chasm.fixture.ast.module.memoryExportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.memoryImportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.memoryIndex
import io.github.charlietap.chasm.fixture.ast.module.module
import io.github.charlietap.chasm.fixture.ast.module.tableExportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.tableImportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.tableIndex
import io.github.charlietap.chasm.fixture.ast.module.tagExportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.tagImportDescriptor
import io.github.charlietap.chasm.fixture.ast.module.tagIndex
import io.github.charlietap.chasm.fixture.ast.module.typeIndex
import io.github.charlietap.chasm.fixture.ast.value.nameValue
import io.github.charlietap.chasm.fixture.executor.instantiator.constantExpression
import io.github.charlietap.chasm.fixture.executor.instantiator.moduleDeclarations
import io.github.charlietap.chasm.fixture.type.constMutability
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionCompositeType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.globalType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.refNullReferenceType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.tableType
import io.github.charlietap.chasm.fixture.type.tagType
import io.github.charlietap.chasm.fixture.type.varMutability
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.RecursiveType
import kotlin.test.Test
import kotlin.test.assertEquals

class ModuleTablePlannerTest {

    @Test
    fun `equal global types share one pool entry`() {

        val declarations = moduleDeclarations(
            globals = listOf(
                GlobalDeclaration(globalType(i32ValueType(), constMutability()), constantExpression(ConstantInstruction.I32Const(1))),
                GlobalDeclaration(globalType(i64ValueType(), varMutability()), constantExpression(ConstantInstruction.I64Const(2L))),
                GlobalDeclaration(globalType(i32ValueType(), constMutability()), constantExpression(ConstantInstruction.I32Const(3))),
            ),
        )
        val planner = moduleTablePlanner(
            declarations,
            RttKeys(emptyList()),
            StructLanes(StoragePlans(emptyList(), RttKeys(emptyList()), STORAGE_FAMILY), emptyList(), StructSizes(ArtifactTarget.HOTSPOT)),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val globals = planner.plan().content.globals

        assertEquals(listOf(globalType(i32ValueType(), constMutability()), globalType(i64ValueType(), varMutability())), globals.types)
        assertEquals(
            listOf(
                GlobalRow(0, ValueSource.Bits(1L)),
                GlobalRow(1, ValueSource.Bits(2L)),
                GlobalRow(0, ValueSource.Bits(3L)),
            ),
            globals.rows,
        )
    }

    @Test
    fun `group keys follow the rtt keys group key per group`() {

        val pair = recursiveType(
            listOf(
                finalSubType(compositeType = functionCompositeType(functionType())),
                finalSubType(compositeType = functionCompositeType(functionType(params = resultType(listOf(i32ValueType()))))),
            ),
            RecursiveType.State.CLOSED,
        )
        val single = recursiveType(
            listOf(finalSubType(compositeType = functionCompositeType(functionType(results = resultType(listOf(i64ValueType())))))),
            RecursiveType.State.CLOSED,
        )
        val types = listOf(DefinedType(pair, 0, 0), DefinedType(pair, 1, 1), DefinedType(single, 0, 2))
        val keys = RttKeys(types)
        val planner = moduleTablePlanner(
            moduleDeclarations(definedTypes = types),
            keys,
            StructLanes(StoragePlans(types, keys, STORAGE_FAMILY), types, StructSizes(ArtifactTarget.HOTSPOT)),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val groupKeys = planner.plan().content.types.groupKeys

        assertEquals(listOf(keys.typeGroupKey(pair), keys.typeGroupKey(single)), groupKeys)
    }

    @Test
    fun `export rows carry the type of the exported index across imported and defined entries`() {

        val declarations = moduleDeclarations(
            imports = listOf(
                Import(nameValue("env"), nameValue("f"), functionImportDescriptor(typeIndex(3u))),
                Import(nameValue("env"), nameValue("t"), tableImportDescriptor(tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Func), limits(1u)))),
                Import(nameValue("env"), nameValue("m"), memoryImportDescriptor(memoryType(i32AddressType(), limits(1u)))),
                Import(nameValue("env"), nameValue("g"), globalImportDescriptor(globalType(i32ValueType(), constMutability()))),
                Import(nameValue("env"), nameValue("e"), tagImportDescriptor(tagType(typeIndex = 5))),
            ),
            functionTypeIndices = intArrayOf(4),
            tables = listOf(
                TableDeclaration(
                    tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Extern), limits(2u)),
                    constantExpression(ConstantInstruction.RefNull(AbstractHeapType.Extern)),
                ),
            ),
            memories = listOf(memoryType(i32AddressType(), limits(2u))),
            tags = listOf(tagType(typeIndex = 6)),
            globals = listOf(GlobalDeclaration(globalType(i64ValueType(), varMutability()), constantExpression(ConstantInstruction.I64Const(0L)))),
            exports = listOf(
                export(nameValue("f0"), functionExportDescriptor(functionIndex(0u))),
                export(nameValue("f1"), functionExportDescriptor(functionIndex(1u))),
                export(nameValue("t0"), tableExportDescriptor(tableIndex(0u))),
                export(nameValue("t1"), tableExportDescriptor(tableIndex(1u))),
                export(nameValue("m0"), memoryExportDescriptor(memoryIndex(0u))),
                export(nameValue("m1"), memoryExportDescriptor(memoryIndex(1u))),
                export(nameValue("g0"), globalExportDescriptor(globalIndex(0u))),
                export(nameValue("g1"), globalExportDescriptor(globalIndex(1u))),
                export(nameValue("e0"), tagExportDescriptor(tagIndex(0u))),
                export(nameValue("e1"), tagExportDescriptor(tagIndex(1u))),
            ),
        )
        val planner = moduleTablePlanner(
            declarations,
            RttKeys(emptyList()),
            StructLanes(StoragePlans(emptyList(), RttKeys(emptyList()), STORAGE_FAMILY), emptyList(), StructSizes(ArtifactTarget.HOTSPOT)),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val exports = planner.plan().content.exports

        assertEquals(
            listOf(
                ExportRow.Function("f0", 0, 3, null, null),
                ExportRow.Function("f1", 1, 4, null, null),
                ExportRow.Table("t0", 0, tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Func), limits(1u))),
                ExportRow.Table("t1", 1, tableType(i32AddressType(), refNullReferenceType(AbstractHeapType.Extern), limits(2u))),
                ExportRow.Memory("m0", 0, memoryType(i32AddressType(), limits(1u))),
                ExportRow.Memory("m1", 1, memoryType(i32AddressType(), limits(2u))),
                ExportRow.Global("g0", 0, globalType(i32ValueType(), constMutability())),
                ExportRow.Global("g1", 1, globalType(i64ValueType(), varMutability())),
                ExportRow.Tag("e0", 0, 5),
                ExportRow.Tag("e1", 1, 6),
            ),
            exports,
        )
    }
}

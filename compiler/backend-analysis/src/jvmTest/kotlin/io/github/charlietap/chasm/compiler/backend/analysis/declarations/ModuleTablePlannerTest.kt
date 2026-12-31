package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.compiled.format.GlobalRow
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionCensus
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.TypeNames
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
import io.github.charlietap.chasm.fixture.ast.module.moduleTagType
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
import io.github.charlietap.chasm.fixture.type.finalSubType
import io.github.charlietap.chasm.fixture.type.functionCompositeType
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32AddressType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.i64ValueType
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.fixture.type.recursiveType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.fixture.type.table.abstractTypeWord
import io.github.charlietap.chasm.fixture.type.table.canonicalTableType
import io.github.charlietap.chasm.fixture.type.table.i32TypeWord
import io.github.charlietap.chasm.fixture.type.table.i64TypeWord
import io.github.charlietap.chasm.fixture.type.table.moduleTypes
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.test.Test
import kotlin.test.assertEquals

class ModuleTablePlannerTest {

    @Test
    fun `equal global types share one pool entry`() {

        val declarations = moduleDeclarations(
            globals = listOf(
                GlobalDeclaration(i32TypeWord(), constantExpression(ConstantInstruction.I32Const(1))),
                GlobalDeclaration(i64TypeWord().mutable(), constantExpression(ConstantInstruction.I64Const(2L))),
                GlobalDeclaration(i32TypeWord(), constantExpression(ConstantInstruction.I32Const(3))),
            ),
        )
        val planner = moduleTablePlanner(
            declarations,
            TypeNames(ModuleTypes.Empty.types),
            StructLanes(StoragePlans(ModuleTypes.Empty, STORAGE_FAMILY), ModuleTypes.Empty, StructSizes(ArtifactTarget.HOTSPOT)),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val globals = planner.plan().content.globals

        assertEquals(listOf(i32TypeWord(), i64TypeWord().mutable()), globals.types)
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
    fun `each distinct recursive type stores one group key`() {

        val pair = recursiveType(
            listOf(
                finalSubType(compositeType = functionCompositeType(functionType())),
                finalSubType(compositeType = functionCompositeType(functionType(params = resultType(listOf(i32ValueType()))))),
            ),
        )
        val single = recursiveType(
            listOf(finalSubType(compositeType = functionCompositeType(functionType(results = resultType(listOf(i64ValueType())))))),
        )
        val types = moduleTypes(listOf(pair, single, pair))
        val names = TypeNames(types.types)
        val planner = moduleTablePlanner(
            moduleDeclarations(types = types),
            names,
            StructLanes(StoragePlans(types, STORAGE_FAMILY), types, StructSizes(ArtifactTarget.HOTSPOT)),
            ReferencedSegments(
                BindingPlan(ModuleIndexSpaces(module()), FunctionCensus(booleanArrayOf()), FunctionCensus(booleanArrayOf()), BindingLimits(8_000, 200)),
                UsedBindings(0),
                ConstantExpressions(module()),
            ),
        )

        val groupKeys = planner.plan().content.types.groupKeys

        assertEquals(names.groupKeys(), groupKeys)
        assertEquals(2, groupKeys.size)
    }

    @Test
    fun `export rows carry the type of the exported index across imported and defined entries`() {

        val declarations = moduleDeclarations(
            imports = listOf(
                Import(nameValue("env"), nameValue("f"), functionImportDescriptor(typeIndex(3u))),
                Import(nameValue("env"), nameValue("t"), tableImportDescriptor(canonicalTableType(i32AddressType(), abstractTypeWord(TypeWord.FUNC, nullable = true), limits(1u)))),
                Import(nameValue("env"), nameValue("m"), memoryImportDescriptor(memoryType(i32AddressType(), limits(1u)))),
                Import(nameValue("env"), nameValue("g"), globalImportDescriptor(i32TypeWord())),
                Import(nameValue("env"), nameValue("e"), tagImportDescriptor(moduleTagType(typeIndex = typeIndex(5u)))),
            ),
            functionTypeIndices = intArrayOf(4),
            tables = listOf(
                TableDeclaration(
                    canonicalTableType(i32AddressType(), abstractTypeWord(TypeWord.EXTERN, nullable = true), limits(2u)),
                    constantExpression(ConstantInstruction.RefNull),
                ),
            ),
            memories = listOf(memoryType(i32AddressType(), limits(2u))),
            tags = listOf(moduleTagType(typeIndex = typeIndex(6u))),
            globals = listOf(GlobalDeclaration(i64TypeWord().mutable(), constantExpression(ConstantInstruction.I64Const(0L)))),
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
            TypeNames(ModuleTypes.Empty.types),
            StructLanes(StoragePlans(ModuleTypes.Empty, STORAGE_FAMILY), ModuleTypes.Empty, StructSizes(ArtifactTarget.HOTSPOT)),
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
                ExportRow.Table("t0", 0, canonicalTableType(i32AddressType(), abstractTypeWord(TypeWord.FUNC, nullable = true), limits(1u))),
                ExportRow.Table("t1", 1, canonicalTableType(i32AddressType(), abstractTypeWord(TypeWord.EXTERN, nullable = true), limits(2u))),
                ExportRow.Memory("m0", 0, memoryType(i32AddressType(), limits(1u))),
                ExportRow.Memory("m1", 1, memoryType(i32AddressType(), limits(2u))),
                ExportRow.Global("g0", 0, i32TypeWord()),
                ExportRow.Global("g1", 1, i64TypeWord().mutable()),
                ExportRow.Tag("e0", 0, 5),
                ExportRow.Tag("e1", 1, 6),
            ),
            exports,
        )
    }
}

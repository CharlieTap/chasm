package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_MODULE
import io.github.charlietap.chasm.compiler.backend.abi.DATA_SOURCE_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.DECLARATIONS_BUILD
import io.github.charlietap.chasm.compiler.backend.abi.INSTALLATION_MEMORY
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_DECLARATIONS_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSetting
import io.github.charlietap.chasm.compiler.backend.abi.ModuleSettings
import io.github.charlietap.chasm.compiler.backend.abi.REQUIRE_BYTE_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.chasm.compiler.backend.dex.abi.method
import io.github.charlietap.dexter.ArrayKind
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.ClassType
import io.github.charlietap.dexter.CodeEmitter
import io.github.charlietap.dexter.ConstructorAccess
import io.github.charlietap.dexter.DexConstructor
import io.github.charlietap.dexter.DexField
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexMethod
import io.github.charlietap.dexter.DexType
import io.github.charlietap.dexter.LiteralOp
import io.github.charlietap.dexter.MemberAccess
import io.github.charlietap.dexter.Reg

internal class ModuleClassWriter(
    private val context: DexModuleContext,
    private val byteArrayBaseOffset: Long,
) {

    private val owner = ClassType(context.names.module())

    fun write(
        destination: MetadataClasses,
        declareClasses: List<String>,
        structClasses: List<String>,
        classes: List<String>,
        installEntries: List<String>,
        constants: String?,
    ) {
        destination.write { file -> writeClass(file, declareClasses, structClasses, classes, installEntries, constants) }
    }

    private fun writeClass(
        file: DexFile,
        declareClasses: List<String>,
        structClasses: List<String>,
        classes: List<String>,
        installEntries: List<String>,
        constants: String?,
    ) {

        val builder = file.addClass(owner, DexType.Object, ClassType(COMPILED_MODULE))

        instance(builder)
        settings(builder)
        resourceRoot(builder)
        classes(builder, classes)
        initializesEagerly(builder)
        buildDeclarations(builder, declareClasses)
        structLanes(builder)
        newStruct(builder, structClasses)
        install(builder, installEntries, constants)
    }

    private fun instance(builder: ClassBuilder) {

        val compiled = DexField(owner, COMPILED_FIELD, owner)
        val constructor = DexConstructor(owner)

        builder.addStaticField(compiled, MemberAccess.Public.final())

        builder.beginStaticInitializer(registerCount = 1).apply {
            newInstance(FIRST, owner)
            invokeConstructor(constructor, FIRST)
            putStatic(FIRST, compiled)
            returnVoid()
            finish()
        }

        builder.beginConstructor(constructor, registerCount = 1, access = ConstructorAccess.Private).apply {
            invokeConstructor(DexConstructor(DexType.Object), self)
            returnVoid()
            finish()
        }
    }

    private fun settings(builder: ClassBuilder) {

        val settings = ModuleSettings(context.options.runtime, ArtifactTarget.ART, byteArrayBaseOffset, mapsFaults = true)

        settings.constants().forEach { setting ->
            when (setting) {
                is ModuleSetting.IntSetting -> constant(builder, setting.name, DexType.Int) {
                    const(FIRST, setting.value)
                }
                is ModuleSetting.LongSetting -> constant(builder, setting.name, DexType.Long) {
                    constWide(FIRST, setting.value)
                }
                is ModuleSetting.BooleanSetting -> constant(builder, setting.name, DexType.Boolean) {
                    const(FIRST, if (setting.value) 1 else 0)
                }
            }
        }
    }

    private fun resourceRoot(builder: ClassBuilder) {
        constant(builder, RESOURCE_ROOT, DexType.String) {
            constString(FIRST, context.entryPath)
        }
    }

    private fun classes(
        builder: ClassBuilder,
        classes: List<String>,
    ) {

        val parts = classes.chunked(CLASSES_PER_METHOD)
        val partMethods = parts.indices.map { part -> DexMethod(owner, "$CLASSES$part", DexType.Void, STRINGS) }

        parts.forEachIndexed { part, names ->
            builder.beginStaticMethod(partMethods[part], registerCount = 3, access = MemberAccess.Private).apply {
                val array = parameter(0)
                names.forEachIndexed { index, name ->
                    const(FIRST, part * CLASSES_PER_METHOD + index)
                    constString(SECOND, name)
                    arrayPut(ArrayKind.Object, SECOND, array, FIRST)
                }
                returnVoid()
                finish()
            }
        }

        builder.beginInstanceMethod(DexMethod(owner, CLASSES, STRINGS), registerCount = 3).apply {
            const(FIRST, classes.size)
            newArray(SECOND, FIRST, STRINGS)
            partMethods.forEach { part -> invokeStatic(part, SECOND) }
            returnValue(SECOND)
            finish()
        }
    }

    private fun initializesEagerly(builder: ClassBuilder) {
        constant(builder, INITIALIZES_EAGERLY, DexType.Boolean) {
            const(FIRST, 1)
        }
    }

    private fun buildDeclarations(
        builder: ClassBuilder,
        declareClasses: List<String>,
    ) {

        val parts = declareClasses.chunked(DECLARES_PER_METHOD)
        val calls = if (parts.size <= 1) {
            declareClasses.map(::declareMethod)
        } else {
            parts.mapIndexed { part, members ->
                val method = DexMethod(owner, "$BUILD_DECLARATIONS$part", DexType.Void, DECLARATIONS_BUILDER)
                builder.beginStaticMethod(method, registerCount = 1, access = MemberAccess.Private).apply {
                    members.forEach { member -> invokeStatic(declareMethod(member), parameter(0)) }
                    returnVoid()
                    finish()
                }
                method
            }
        }

        builder.beginInstanceMethod(DexMethod(owner, BUILD_DECLARATIONS, MODULE_DECLARATIONS, DATA_SOURCE), registerCount = 3).apply {
            newInstance(FIRST, DECLARATIONS_BUILDER)
            invokeConstructor(DexConstructor(DECLARATIONS_BUILDER), FIRST)
            calls.forEach { call -> invokeStatic(call, FIRST) }
            invokeVirtual(DECLARATIONS_BUILD.method, FIRST, parameter(0))
            moveResult(FIRST)
            returnValue(FIRST)
            finish()
        }
    }

    private fun structLanes(builder: ClassBuilder) {

        val lanes = context.plan.types.lanes.encode()

        builder.beginInstanceMethod(DexMethod(owner, STRUCT_LANES, LONGS), registerCount = 3).apply {
            const(FIRST, lanes.size)
            newArray(SECOND, FIRST, LONGS)
            if (lanes.isNotEmpty()) {
                fillArrayData(SECOND, lanes)
            }
            returnValue(SECOND)
            finish()
        }
    }

    private fun newStruct(
        builder: ClassBuilder,
        structClasses: List<String>,
    ) {

        val groups = context.plan.types.lanes.structs.keys.map { type -> type / STRUCTS_PER_GROUP }.distinct()

        builder.beginInstanceMethod(DexMethod(owner, NEW_STRUCT, DexType.Object, DexType.Int, DexType.Object), registerCount = 5).apply {

            val type = parameter(0)
            val rtt = parameter(1)
            val cases = groups.map { group -> group to label() }
            val missing = label()

            if (cases.isNotEmpty()) {
                val first = groups.first()
                val table = labelTable(first, groups.last() - first + 1, missing)
                cases.forEach { (group, label) -> table[group - first] = label }
                binary(LiteralOp.DivInt, FIRST, type, STRUCTS_PER_GROUP)
                packedSwitch(FIRST, table)
            }

            bind(missing)
            invokeStatic(UNREACHABLE.method)
            const(FIRST, 0)
            returnValue(FIRST)

            cases.forEachIndexed { index, (_, label) ->
                bind(label)
                moveObject(SECOND, rtt)
                checkCast(SECOND, RTT)
                invokeStatic(newStructMethod(structClasses[index]), type, SECOND)
                moveResult(FIRST)
                returnValue(FIRST)
            }

            finish()
        }
    }

    private fun install(
        builder: ClassBuilder,
        installEntries: List<String>,
        constants: String?,
    ) {

        val binding = ClassType(context.bindingType)
        val method = DexMethod(owner, INSTALL, DexType.Void, INSTALLATION)

        builder.beginInstanceMethod(method, registerCount = 4).apply {

            val installation = parameter(0)

            if (context.inlineMemory != null) {
                const(FIRST, 0)
                invokeVirtual(INSTALLATION_MEMORY.method, installation, FIRST)
                moveResult(SECOND)
                invokeStatic(REQUIRE_BYTE_ARRAY.method, SECOND)
            }

            newInstance(SECOND, binding)
            invokeConstructor(DexConstructor(binding, INSTALLATION), SECOND, installation)

            installEntries.forEach { group -> invokeStatic(installEntriesMethod(group, context.bindingType), installation, SECOND) }
            if (constants != null) {
                invokeStatic(DexMethod(ClassType(constants), INITIALIZE, DexType.Void, INSTALLATION), installation)
            }

            returnVoid()
            finish()
        }
    }

    private inline fun constant(
        builder: ClassBuilder,
        name: String,
        type: DexType,
        load: CodeEmitter.() -> Unit,
    ) {
        builder.beginInstanceMethod(DexMethod(owner, name, type), registerCount = 3).apply {
            load()
            returnValue(FIRST)
            finish()
        }
    }

    private companion object {
        const val COMPILED_FIELD = "COMPILED"
        const val RESOURCE_ROOT = "resourceRoot"
        const val CLASSES = "classes"
        const val INITIALIZES_EAGERLY = "initializesEagerly"
        const val BUILD_DECLARATIONS = "buildDeclarations"
        const val STRUCT_LANES = "structLanes"
        const val INSTALL = "install"
        const val INITIALIZE = "initialize"
        const val CLASSES_PER_METHOD = 256
        const val DECLARES_PER_METHOD = 256

        val FIRST = Reg(0)
        val SECOND = Reg(1)

        val INSTALLATION = ClassType(CODE_INSTALLATION)
        val RTT = ClassType(RTT_TYPE)
        val STRINGS = DexType.String.array()
        val LONGS = DexType.Long.array()
        val MODULE_DECLARATIONS = ClassType(MODULE_DECLARATIONS_TYPE)
        val DATA_SOURCE = ClassType(DATA_SOURCE_TYPE)
    }
}

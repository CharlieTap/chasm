package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_STRUCT
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_NEW_STRUCT
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_STRUCT_LANES
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructStorage
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.binding.pushLongs
import io.github.charlietap.chasm.compiler.backend.jvm.gc.allocateStruct
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.jvm.lower.labelTable
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassBuilder
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.LocalKind
import io.github.charlietap.klaas.MemberAccess

internal interface ModuleStructsLowerer {

    fun lower(
        module: ClassModuleContext,
        owner: String,
        klass: ClassBuilder,
        symbols: ClassSymbols,
        structClasses: List<StagedClass>,
        output: JvmOutput,
    )
}

internal class ModuleStructMethodsLowerer : ModuleStructsLowerer {

    override fun lower(
        module: ClassModuleContext,
        owner: String,
        klass: ClassBuilder,
        symbols: ClassSymbols,
        structClasses: List<StagedClass>,
        output: JvmOutput,
    ) {

        klass.instanceMethod(MODULE_STRUCT_LANES.copy(owner = owner), symbols) {
            pushLongs(module.structLanes.encode())
            returnValue(LocalKind.Reference)
        }
        klass.instanceMethod(MODULE_NEW_STRUCT.copy(owner = owner), symbols) {
            newStruct(module, structGroups(module.structLanes).keys.sorted())
        }
        structClasses.forEach { structClass -> output.classFile(structClass.internalName, structClass.bytes) }
    }
}

internal interface StructGroupsLowerer {

    fun lower(
        context: ClassTypeContext,
        output: JvmOutput,
    ): List<String>
}

internal class StructGroupClassesLowerer : StructGroupsLowerer {

    override fun lower(
        context: ClassTypeContext,
        output: JvmOutput,
    ): List<String> {

        val structs = context.structLanes.structs
        val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }
        val symbols = ClassSymbols()

        return structGroups(context.structLanes).map { (group, types) ->
            val descriptor = context.names.structs(group)
            val owner = internalName(descriptor)
            output.classFile(owner, groupClass(klaas, symbols, descriptor, types, structs))
            owner
        }
    }
}

internal fun structGroups(lanes: StructLanes): Map<Int, List<Int>> {
    return lanes.structs.keys.groupBy { index -> index / TYPES_PER_GROUP }
}

private fun Emitter.newStruct(
    module: ClassModuleContext,
    groups: List<Int>,
) {

    if (groups.isEmpty()) {
        unreachable()
        return
    }

    val labels = groups.map { label() }
    val missing = label()
    load(LocalKind.Int, 1)
    int(TYPES_PER_GROUP)
    insn(Instruction.DivInt)
    lookupSwitch(missing, groups.toIntArray(), labelTable(labels.size) { index -> labels[index] })

    groups.forEachIndexed { position, group ->
        place(labels[position])
        load(LocalKind.Int, 1)
        load(LocalKind.Reference, 2)
        checkCast(RTT_TYPE)
        invokeStatic(MethodRef(module.names.structs(group), MODULE_NEW_STRUCT.name, STATIC_NEW_STRUCT_PARAMETERS, COMPILED_STRUCT))
        returnValue(LocalKind.Reference)
    }

    place(missing)
    unreachable()
}

private fun groupClass(
    klaas: Klaas,
    symbols: ClassSymbols,
    owner: String,
    types: List<Int>,
    structs: Map<Int, StructStorage>,
): ByteArray {

    val klass = klaas.beginClass(symbols.classType(owner), access = ClassAccess.PackageFinal)

    klass.method(MethodRef(owner, MODULE_NEW_STRUCT.name, STATIC_NEW_STRUCT_PARAMETERS, COMPILED_STRUCT), symbols, MemberAccess.Package) {
        val first = types.first()
        val last = types.last()
        val missing = label()
        val labels = Array(last - first + 1) { missing }
        types.forEach { type -> labels[type - first] = label() }
        load(LocalKind.Int, 0)
        tableSwitch(first, missing, labelTable(labels.size) { index -> labels[index] })

        types.forEach { type ->
            place(labels[type - first])
            allocateStruct(structs.getValue(type)) {
                load(LocalKind.Reference, 1)
            }
            returnValue(LocalKind.Reference)
        }

        place(missing)
        unreachable()
    }

    return klass.finish()
}

private fun Emitter.unreachable() {
    invokeStatic(UNREACHABLE)
    insn(Instruction.Pop)
    insn(Instruction.PushNull)
    throwValue()
}

private const val TYPES_PER_GROUP = 128

private val STATIC_NEW_STRUCT_PARAMETERS = listOf("I", RTT_TYPE)

package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.BYTE_ARRAY_BASE
import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.INSTALLATION_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.installationAccessor
import io.github.charlietap.chasm.compiler.backend.abi.installationIndex
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingPartField
import io.github.charlietap.chasm.compiler.backend.jvm.lower.Emitter
import io.github.charlietap.chasm.compiler.backend.module.BoundField
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.LocalKind
import io.github.charlietap.klaas.MemberAccess

internal interface BindingLowerer {

    fun lower(
        module: ClassModuleContext,
        used: UsedBindings,
        output: JvmOutput,
    )
}

internal class BindingClassLowerer : BindingLowerer {

    override fun lower(
        module: ClassModuleContext,
        used: UsedBindings,
        output: JvmOutput,
    ) {

        val binding = module.plan.binding
        val fieldsByPart = used.ordinals().map { ordinal -> binding.field(binding.resource(ordinal)) }.groupBy(BoundField::part)
        val parts = (fieldsByPart.keys + GeneratedClassNames.ROOT_BINDING_PART).distinct().sorted()
        val heldParts = parts.filter { part -> part != GeneratedClassNames.ROOT_BINDING_PART }
        val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }
        val symbols = ClassSymbols()

        parts.forEach { part ->
            val type = module.names.binding(part)
            val held = if (part == GeneratedClassNames.ROOT_BINDING_PART) heldParts else emptyList()
            output.classFile(internalName(type), bindingClass(klaas, symbols, module, type, fieldsByPart[part].orEmpty(), held))
        }
    }
}

private fun bindingClass(
    klaas: Klaas,
    symbols: ClassSymbols,
    module: ClassModuleContext,
    type: String,
    fields: List<BoundField>,
    heldParts: List<Int>,
): ByteArray {

    val klass = klaas.beginClass(symbols.classType(type), access = ClassAccess.PublicFinal)
    fields.forEach { field -> klass.addInstanceField(symbols.field(RuntimeField(type, field.name, field.descriptor)), MemberAccess.Package) }
    heldParts.forEach { held -> klass.addInstanceField(symbols.field(partField(module, type, held)), MemberAccess.Package) }

    val chunks = fields.chunked(module.plan.binding.limits.fieldsPerMethod)
    val chunkMethods = chunks.indices.map { chunk -> MethodRef(type, "bind$chunk", listOf(type, CODE_INSTALLATION), "V") }
    klass.constructor(MethodRef(type, "<init>", listOf(CODE_INSTALLATION), "V"), symbols) {
        load(LocalKind.Reference, 0)
        initializeThis(ClassModuleContext.OBJECT_CONSTRUCTOR)
        heldParts.forEach { held ->
            val heldType = module.names.binding(held)
            load(LocalKind.Reference, 0)
            new(heldType)
            insn(Instruction.Dup)
            load(LocalKind.Reference, 1)
            invokeSpecial(MethodRef(heldType, "<init>", listOf(CODE_INSTALLATION), "V"))
            putField(partField(module, type, held))
        }
        chunkMethods.forEach { chunkMethod ->
            load(LocalKind.Reference, 0)
            load(LocalKind.Reference, 1)
            invokeStatic(chunkMethod)
        }
        returnVoid()
    }
    chunks.forEachIndexed { chunk, chunkFields ->
        klass.method(chunkMethods[chunk], symbols, MemberAccess.Private) {
            chunkFields.forEach { field ->
                load(LocalKind.Reference, 0)
                loadInstalled(module.plan.binding.resource(field.ordinal), field.descriptor, INSTALLATION_PARAMETER)
                putField(RuntimeField(type, field.name, field.descriptor))
            }
            returnVoid()
        }
    }

    return klass.finish()
}

private fun partField(
    module: ClassModuleContext,
    type: String,
    held: Int,
): RuntimeField {
    return RuntimeField(type, bindingPartField(held), module.names.binding(held))
}

internal fun Emitter.loadInstalled(
    resource: Resource,
    descriptor: String,
    installationLocal: Int,
) {
    when (resource) {
        Resource.Unsafe -> {
            invokeStatic(UNSAFE_INSTANCE)
            return checkCast(UNSAFE_TYPE)
        }
        Resource.ByteArrayBase -> return invokeStatic(BYTE_ARRAY_BASE)
        else -> Unit
    }
    load(LocalKind.Reference, installationLocal)
    val accessor = when (resource) {
        Resource.Instance -> return invokeVirtual(INSTALLATION_INSTANCE)
        else -> {
            val accessor = installationAccessor(resource) ?: error("$resource has no binding field")
            int(installationIndex(resource))
            accessor
        }
    }
    invokeVirtual(accessor)
    if (accessor.returns != descriptor) {
        checkCast(descriptor)
    }
}

private const val INSTALLATION_PARAMETER = 1

package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.abi.CODE_INSTALLATION
import io.github.charlietap.chasm.compiler.backend.abi.INSTALL
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.dex.abi.installEntriesClass
import io.github.charlietap.chasm.compiler.backend.dex.abi.method
import io.github.charlietap.dexter.ClassAccess
import io.github.charlietap.dexter.ClassBuilder
import io.github.charlietap.dexter.ClassType
import io.github.charlietap.dexter.CodeEmitter
import io.github.charlietap.dexter.DexConstructor
import io.github.charlietap.dexter.DexFile
import io.github.charlietap.dexter.DexMethod
import io.github.charlietap.dexter.DexType
import io.github.charlietap.dexter.MemberAccess
import io.github.charlietap.dexter.Reg

internal fun interface InstallLowerer {
    fun lower(
        destination: MetadataClasses,
        entryPath: String,
        bindingClass: String,
        entries: Map<Int, EntryRef>,
    ): List<String>
}

internal class InstallEntriesLowerer : InstallLowerer {
    override fun lower(
        destination: MetadataClasses,
        entryPath: String,
        bindingClass: String,
        entries: Map<Int, EntryRef>,
    ): List<String> {

        val groups = entries.entries.chunked(INSTALLS_PER_CLASS)
        val groupClasses = groups.indices.map { group -> installEntriesClass(entryPath, group) }
        groups.forEachIndexed { group, installs ->
            destination.write { file -> entriesClass(file, groupClasses[group], bindingClass, installs.chunked(INSTALLS_PER_METHOD)) }
        }

        return groupClasses
    }
}

internal fun installEntriesMethod(
    group: String,
    bindingClass: String,
): DexMethod {
    return installMethod(group, bindingClass, 0)
}

private fun entriesClass(
    file: DexFile,
    owner: String,
    bindingClass: String,
    installGroups: List<List<Map.Entry<Int, EntryRef>>>,
) {

    val builder = file.addClass(ClassType(owner), DexType.Object, access = ClassAccess.PackageFinal)
    val install = INSTALL.method
    val bindingType = ClassType(bindingClass)

    builder.installMethod(owner, bindingClass, 0, MemberAccess.Package) { installation, binding ->
        installGroups.indices.forEach { group -> invokeStatic(installMethod(owner, bindingClass, group + 1), installation, binding) }
    }
    installGroups.forEachIndexed { group, installs ->
        builder.installMethod(owner, bindingClass, group + 1) { installation, binding ->
            installs.forEach { (function, entry) ->
                val type = ClassType(entry.descriptor)
                newInstance(OBJECT, type)
                const(NUMBER, entry.id)
                invokeConstructor(DexConstructor(type, bindingType, DexType.Int), OBJECT, binding, NUMBER)
                const(INDEX, function)
                invokeVirtual(install, installation, INDEX, OBJECT)
            }
        }
    }
}

private inline fun ClassBuilder.installMethod(
    owner: String,
    bindingClass: String,
    number: Int,
    access: MemberAccess = MemberAccess.Private,
    body: CodeEmitter.(Reg, Reg) -> Unit,
) {
    beginStaticMethod(installMethod(owner, bindingClass, number), registerCount = SCRATCH + 2, access = access).apply {
        body(parameter(0), parameter(1))
        returnVoid()
        finish()
    }
}

private fun installMethod(
    owner: String,
    bindingClass: String,
    number: Int,
): DexMethod {
    return MethodRef(owner, "$INSTALL_ENTRIES$number", listOf(CODE_INSTALLATION, bindingClass), "V").method
}

private val INDEX = Reg(2)
private val NUMBER = Reg(3)
private val OBJECT = Reg(4)
private const val SCRATCH = 6

private const val INSTALLS_PER_METHOD = 400

private const val INSTALLS_PER_CLASS = 8_000

private const val INSTALL_ENTRIES = "installEntries"

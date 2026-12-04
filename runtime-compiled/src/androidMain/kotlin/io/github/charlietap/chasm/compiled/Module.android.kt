package io.github.charlietap.chasm.compiled

import android.os.Build
import io.github.charlietap.chasm.compiled.internal.AttributeFileKeyReader
import io.github.charlietap.chasm.compiled.internal.DexInputOpener
import io.github.charlietap.chasm.compiled.internal.JarInputOpener
import io.github.charlietap.chasm.compiled.internal.LoadedModules
import io.github.charlietap.chasm.compiled.internal.ParentClasses
import io.github.charlietap.chasm.compiled.internal.RuntimeLoadedCode
import io.github.charlietap.chasm.compiled.internal.StoredEntryMapper
import io.github.charlietap.chasm.compiled.internal.compiledModuleReader
import io.github.charlietap.chasm.embedding.error.ModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module

fun module(
    input: DexInput,
    className: String,
): ChasmResult<Module, ModuleError> {

    val parent = CompiledModule::class.java.classLoader
    val modules = LoadedModules(ParentClasses(parent), RuntimeLoadedCode(), compiledModuleReader())
    val opener = DexInputOpener(parent, Build.VERSION.SDK_INT, JarInputOpener(AttributeFileKeyReader(), StoredEntryMapper()))
    val opened = when (val result = opener.open(input)) {
        is ChasmResult.Success -> result.result
        is ChasmResult.Error -> return result
    }

    return modules.module(opened, className)
}

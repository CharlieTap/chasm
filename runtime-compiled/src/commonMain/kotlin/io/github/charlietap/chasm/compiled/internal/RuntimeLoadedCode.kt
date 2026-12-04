package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.embedding.error.ModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import java.lang.reflect.Modifier

internal class RuntimeLoadedCode {

    fun entry(
        loader: ClassLoader,
        className: String,
    ): ChasmResult<Class<*>, ModuleError> {
        return try {
            ChasmResult.Success(loader.loadClass(className))
        } catch (_: ClassNotFoundException) {
            malformed("class $className was not found")
        } catch (failure: LinkageError) {
            malformed("class $className does not link against this runtime: $failure")
        }
    }

    fun compiled(entry: Class<*>): ChasmResult<CompiledModule, ModuleError> {

        val className = entry.name
        val compiled = try {
            val field = entry.getDeclaredField(COMPILED_FIELD)
            if (Modifier.isStatic(field.modifiers) && Modifier.isPublic(field.modifiers)) {
                field.get(null) as? CompiledModule
            } else {
                null
            }
        } catch (_: ReflectiveOperationException) {
            null
        } catch (failure: LinkageError) {
            return malformed("class $className does not link against this runtime: $failure")
        }

        return if (compiled == null) {
            malformed("class $className is not a compiled module")
        } else {
            ChasmResult.Success(compiled)
        }
    }

    private companion object {
        const val COMPILED_FIELD = "COMPILED"
    }
}

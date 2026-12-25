package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import java.io.IOException
import java.lang.reflect.Modifier

internal class RuntimeLoadedCode {

    fun entry(
        loader: ClassLoader,
        className: String,
    ): ChasmResult<Class<*>, CompiledModuleError> {
        return try {
            ChasmResult.Success(loader.loadClass(className))
        } catch (failure: ClassNotFoundException) {
            if (failure.cause is IOException) {
                unreadable("class $className cannot be read")
            } else {
                malformed("class $className was not found")
            }
        } catch (failure: UnsupportedClassVersionError) {
            incompatible("class $className does not link against this runtime: $failure")
        } catch (failure: ClassFormatError) {
            malformed("class $className is not a class file: $failure")
        } catch (failure: LinkageError) {
            incompatible("class $className does not link against this runtime: $failure")
        }
    }

    fun compiled(entry: Class<*>): ChasmResult<CompiledModule, CompiledModuleError> {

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
            return incompatible("class $className does not link against this runtime: $failure")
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

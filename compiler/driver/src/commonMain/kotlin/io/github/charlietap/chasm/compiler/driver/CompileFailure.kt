package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.frontend.CompilationError

@InternalChasmApi
sealed interface CompileFailure {

    class Source(
        val failure: SourceFailure,
    ) : CompileFailure

    class Frontend(
        val functions: Map<Int, CompilationError>,
    ) : CompileFailure

    class Functions(
        val reasons: Map<Int, String>,
    ) : CompileFailure

    class Unsupported(
        val message: String,
    ) : CompileFailure

    class OutputTooLarge(
        val message: String,
    ) : CompileFailure

    companion object {

        fun of(failure: EmissionFailure): CompileFailure {
            return when (failure) {
                is EmissionFailure.TooLarge -> OutputTooLarge(failure.message)
                is EmissionFailure.Unsupported -> Unsupported(failure.message)
            }
        }
    }
}

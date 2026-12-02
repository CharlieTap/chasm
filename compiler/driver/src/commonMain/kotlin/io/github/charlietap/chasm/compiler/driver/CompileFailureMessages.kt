package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
enum class FailureStage {
    INPUT,
    DECODE,
    VALIDATION,
    CONFIGURATION,
    GENERATION,
}

@InternalChasmApi
class CompileFailureText(
    val stage: FailureStage,
    val message: String,
    val functions: List<Int>,
)

@InternalChasmApi
class CompileFailureMessages {

    fun of(failure: CompileFailure): CompileFailureText {
        return when (failure) {
            is CompileFailure.Source -> CompileFailureText(stage(failure.failure), failure.failure.message, emptyList())
            is CompileFailure.Frontend -> {
                val reasons = failure.functions.mapValues { (_, reason) -> reason.toString() }
                CompileFailureText(FailureStage.GENERATION, "cannot compile functions: ${functionList(reasons)}", reasons.keys.toList())
            }
            is CompileFailure.Functions -> CompileFailureText(FailureStage.GENERATION, "cannot generate functions: ${functionList(failure.reasons)}", failure.reasons.keys.toList())
            is CompileFailure.Unsupported -> CompileFailureText(FailureStage.GENERATION, failure.message, emptyList())
            is CompileFailure.OutputTooLarge -> CompileFailureText(FailureStage.GENERATION, failure.message, emptyList())
        }
    }

    private fun stage(failure: SourceFailure): FailureStage {
        return when (failure) {
            is SourceFailure.Unreadable -> FailureStage.INPUT
            is SourceFailure.Undecodable -> FailureStage.DECODE
            is SourceFailure.Invalid -> FailureStage.VALIDATION
            is SourceFailure.OverLimit -> FailureStage.CONFIGURATION
            is SourceFailure.Unsupported -> FailureStage.GENERATION
        }
    }

    private fun functionList(reasons: Map<Int, String>): String {

        val listed = reasons.entries.take(LISTED_FUNCTIONS).joinToString { (index, reason) -> "$index ($reason)" }
        val remaining = reasons.size - LISTED_FUNCTIONS

        return if (remaining > 0) "$listed and $remaining more" else listed
    }

    private companion object {
        const val LISTED_FUNCTIONS = 10
    }
}

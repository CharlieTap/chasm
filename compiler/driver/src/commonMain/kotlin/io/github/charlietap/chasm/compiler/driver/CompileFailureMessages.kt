package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
enum class FailureKind {
    UNREADABLE,
    MALFORMED,
    INVALID,
    LIMIT_EXCEEDED,
    UNSUPPORTED,
    GENERATION_FAILED,
}

@InternalChasmApi
class CompileFailureDescription(
    val kind: FailureKind,
    val message: String,
    val functionIndices: Set<Int>,
)

@InternalChasmApi
class CompileFailureMessages {

    fun of(failure: CompileFailure): CompileFailureDescription {
        return when (failure) {
            is CompileFailure.Source -> CompileFailureDescription(kind(failure.failure), failure.failure.message, emptySet())
            is CompileFailure.Frontend -> {
                val reasons = failure.functions.mapValues { (_, reason) -> reason.toString() }
                CompileFailureDescription(FailureKind.UNSUPPORTED, "cannot compile functions: ${functionList(reasons)}", reasons.keys)
            }
            is CompileFailure.Functions -> CompileFailureDescription(FailureKind.GENERATION_FAILED, "cannot generate functions: ${functionList(failure.reasons)}", failure.reasons.keys)
            is CompileFailure.Unsupported -> CompileFailureDescription(FailureKind.UNSUPPORTED, failure.message, emptySet())
            is CompileFailure.OutputTooLarge -> CompileFailureDescription(FailureKind.GENERATION_FAILED, failure.message, emptySet())
        }
    }

    private fun kind(failure: SourceFailure): FailureKind {
        return when (failure) {
            is SourceFailure.Unreadable -> FailureKind.UNREADABLE
            is SourceFailure.Undecodable -> FailureKind.MALFORMED
            is SourceFailure.Invalid -> FailureKind.INVALID
            is SourceFailure.OverLimit -> FailureKind.LIMIT_EXCEEDED
            is SourceFailure.Unsupported -> FailureKind.UNSUPPORTED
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

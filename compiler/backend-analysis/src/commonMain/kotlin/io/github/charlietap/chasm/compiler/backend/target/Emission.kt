package io.github.charlietap.chasm.compiler.backend.target

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts
import io.github.charlietap.chasm.compiler.backend.shape.FunctionOutcome
import io.github.charlietap.chasm.compiler.backend.shape.StagedClass
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.StagedResource
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites

@InternalChasmApi
class UnitOutcomes<out F>(
    val unit: CodeUnit,
    val functions: List<FunctionOutcome>,
    val facts: EmissionFacts,
    val code: StagedCode<F>,
)

@InternalChasmApi
sealed interface UnitResult<out F> {

    class Written<out F>(
        val outcomes: UnitOutcomes<F>,
    ) : UnitResult<F>

    class TooLarge(
        val unit: CodeUnit,
        val message: String,
    ) : UnitResult<Nothing>

    class Unsupported(
        val unit: CodeUnit,
        val message: String,
    ) : UnitResult<Nothing>
}

@InternalChasmApi
sealed interface EmissionFailure {

    class TooLarge(
        val message: String,
    ) : EmissionFailure

    class Unsupported(
        val message: String,
    ) : EmissionFailure
}

@InternalChasmApi
class FunctionOutcomes<out F>(
    private val outcomes: Array<FunctionOutcome?>,
    val facts: EmissionFacts,
    val units: List<UnitOutcomes<F>>,
    val signatures: StagedCode<F>,
    val entries: List<StagedCode<F>>,
) {

    fun outcome(function: Int): FunctionOutcome {
        return checkNotNull(outcomes[function]) { "function $function has no outcome" }
    }

    fun chunkStarts(function: Int): IntArray {
        return when (val outcome = outcomes[function]) {
            is FunctionOutcome.Emitted -> outcome.chunkStarts
            else -> IntArray(0)
        }
    }

    fun rejected(): Map<Int, String> {

        val rejected = LinkedHashMap<Int, String>()
        outcomes.forEachIndexed { function, outcome ->
            if (outcome is FunctionOutcome.Rejected) {
                rejected[function] = outcome.reason
            }
        }

        return rejected
    }
}

@InternalChasmApi
class SourceFacts(
    val module: Module,
    val trapSites: Map<Int, FunctionTrapSites>,
)

@InternalChasmApi
class SealedModule(
    val moduleClass: String,
    val classes: List<String>,
    val classFiles: List<StagedClass>,
    val dexFiles: List<ByteArray>,
    val resources: List<StagedResource>,
)

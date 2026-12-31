@file:OptIn(ExperimentalAtomicApi::class)

package io.github.charlietap.chasm.decoder.parallel

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.decoder.ModuleHeaderDecoder
import io.github.charlietap.chasm.decoder.ModuleSectionsDecoder
import io.github.charlietap.chasm.decoder.decoder.section.SectionDecoder
import io.github.charlietap.chasm.decoder.error.ModuleDecodeError
import io.github.charlietap.chasm.decoder.error.WasmDecodeError
import io.github.charlietap.chasm.decoder.section.CodeSection
import io.github.charlietap.chasm.decoder.section.SectionType
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal fun decodeSections(
    context: ParallelDecoderContext,
    scope: ParallelTaskScope,
) {
    val preludeFailure = decodePrelude(context)
    if (preludeFailure != null) {
        context.observerState.store(ObserverState.NONE)
        context.failures.report(PRELUDE_ORDER, preludeFailure)
        return
    }
    scope.ensureActive()
    context.observerState.store(observePrelude(context))
    scope.ensureActive()

    val remainderFailure = decodeRemainder(context)
    if (remainderFailure != null) {
        context.failures.report(REMAINDER_ORDER, remainderFailure)
    } else if (context.observerState.load() == ObserverState.FOLLOWING) {
        context.observer?.remainder(context.builder.decodedDataSegments)
    }
}

/** Decodes the header and the type section, which every body refers to. */
internal fun decodeTypes(context: ParallelDecoderContext): WasmDecodeError? = failureOf {
    binding {
        context.builder = ModuleHeaderDecoder(context.sectionContext).bind()
        context.lastSection = ModuleSectionsDecoder(
            context = context.sectionContext,
            builder = context.builder,
            previous = SectionType.Custom,
            accepts = { section -> section <= SectionType.Type.id },
        ).bind()
    }
}

/** Decodes every section between the type section and the code section. */
private fun decodePrelude(context: ParallelDecoderContext): WasmDecodeError? = failureOf {
    binding {
        context.lastSection = ModuleSectionsDecoder(
            context = context.sectionContext,
            builder = context.builder,
            previous = context.lastSection,
            accepts = { section -> section != SectionType.Code.id },
        ).bind()
        if (!context.sectionReader.exhausted() && SectionType.Code.ordinal <= context.lastSection.ordinal) {
            Err(ModuleDecodeError.ModuleMalformed).bind<Unit>()
        }
    }
}

/** Decodes every section from the code section on, skipping over the function bodies. */
private fun decodeRemainder(context: ParallelDecoderContext): WasmDecodeError? = failureOf {
    binding {
        ModuleSectionsDecoder(
            context = context.sectionContext,
            builder = context.builder,
            previous = context.lastSection,
            sectionDecoder = { sectionContext ->
                SectionDecoder(sectionContext) { codeContext ->
                    context.sectionReader.skip(codeContext.sectionSize.size.toInt())
                    Ok(CodeSection(emptyList()))
                }
            },
        ).bind()
    }
}

private fun observePrelude(context: ParallelDecoderContext): ObserverState {
    val observer = context.observer ?: return ObserverState.NONE
    val prelude = context.builder.prelude()
    // a module without a function type for every body is malformed, which build reports
    if (prelude.functions.size != context.bodies.size) return ObserverState.NONE

    return if (observer.prelude(prelude, context.builder.declaredDataCount)) ObserverState.FOLLOWING else ObserverState.NONE
}

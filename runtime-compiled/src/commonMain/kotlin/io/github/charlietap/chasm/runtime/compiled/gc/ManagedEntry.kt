package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.executor.invoker.compiled.closeFrame
import io.github.charlietap.chasm.executor.invoker.compiled.saveStack
import io.github.charlietap.chasm.executor.invoker.thread.traceableTrap
import io.github.charlietap.chasm.runtime.compiled.ModuleCompiledFrames
import io.github.charlietap.chasm.runtime.diagnostic.CompiledFrames
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.exception.InvocationException
import io.github.charlietap.chasm.runtime.execution.ExecutionContext
import io.github.charlietap.chasm.runtime.instance.FunctionInstance
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.store.Store
import kotlin.reflect.KClass

internal val managedEntryClass: KClass<*> = ManagedEntry::class

private val MANAGED_ENTRY = ManagedEntry()

internal fun enterObjects(
    context: ExecutionContext,
    function: FunctionInstance,
    words: LongArray,
    references: Array<Any?>,
    pending: PendingExceptions,
): InvocationError? {
    return MANAGED_ENTRY.enter(context, function, words, references, pending)
}

private class ManagedEntry {

    fun enter(
        context: ExecutionContext,
        function: FunctionInstance,
        words: LongArray,
        references: Array<Any?>,
        pending: PendingExceptions,
    ): InvocationError? {

        val store = context.store
        val interrupt = store.interrupt
        val depth = interrupt.depth
        if (interrupt.enabled) {
            if (depth == 0 && interrupt.requested) {
                interrupt.requested = false
            }
            interrupt.depth = depth + 1
        }

        val stack = saveStack(context)

        return try {
            context.compiledCallDepth = store.compiledCallDepth
            callObjects(context, context.instance, function, words, references, context.compiledCallDepth)
            if (context.compiledUnwinding) holdThrown(context, pending) else null
        } catch (exception: InvocationException) {
            closeFrame(context, stack)
            if (context.config.stacktraces) traceableTrap(store, context.vstack, exception, entryIp(function)) else exception.error
        } catch (fault: ClassCastException) {
            closeFrame(context, stack)
            generatedFault(context, fault, InvocationError.FailedToCastReference, function) ?: throw fault
        } catch (fault: NullPointerException) {
            closeFrame(context, stack)
            generatedFault(context, fault, InvocationError.NonNullReferenceExpected, function) ?: throw fault
        } catch (fault: ArrayIndexOutOfBoundsException) {
            closeFrame(context, stack)
            generatedFault(context, fault, InvocationError.ArrayOperationOutOfBounds, function) ?: throw fault
        } catch (failure: Throwable) {
            closeFrame(context, stack)
            throw failure
        } finally {
            if (interrupt.enabled) {
                interrupt.depth = depth
            }
        }
    }
}

private fun generatedFault(
    context: ExecutionContext,
    fault: RuntimeException,
    error: InvocationError,
    function: FunctionInstance,
): InvocationError? {

    val top = fault.stackTrace.firstOrNull() ?: return null
    if (!mapsGeneratedFault(context.store, top)) {
        return null
    }

    val exception = InvocationException(error)
    exception.initCause(fault)
    exception.stackTrace = fault.stackTrace

    return if (context.config.stacktraces) traceableTrap(context.store, context.vstack, exception, entryIp(function)) else error
}

internal fun mapsGeneratedFault(
    store: Store,
    element: StackTraceElement,
): Boolean {

    var previous: ModuleInstance? = null
    for (candidate in store.functions) {
        val module = (candidate as? FunctionInstance.WasmFunction)?.module ?: continue
        if (module === previous) {
            continue
        }
        previous = module
        val frames = module.compiledFrames as? ModuleCompiledFrames ?: continue
        if (frames.mapsFaults && frames.function(element.className, element.methodName) != CompiledFrames.NOT_COMPILED) {
            return true
        }
    }

    return false
}

private fun holdThrown(
    context: ExecutionContext,
    pending: PendingExceptions,
): InvocationError {

    if (context.managedException == null) {
        context.managedException = pending.take()
    }
    context.compiledUnwinding = false

    return InvocationError.ThrownException
}

private fun entryIp(function: FunctionInstance): Int {
    return (function as? FunctionInstance.WasmFunction)?.callStrategy?.entryIp ?: -1
}

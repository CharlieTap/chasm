package io.github.charlietap.chasm.compiled.script.action

import io.github.charlietap.chasm.compiled.script.ScriptContext
import io.github.charlietap.chasm.compiled.script.value.ValueMapper
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.fold
import io.github.charlietap.sweet.lib.action.InvokeAction
import io.github.charlietap.sweet.lib.command.Command

typealias InvokeActionRunner = (ScriptContext, Command, InvokeAction) -> ActionResult

fun InvokeActionRunner(
    context: ScriptContext,
    command: Command,
    action: InvokeAction,
) = InvokeActionRunner(
    context = context,
    command = command,
    action = action,
    valueMapper = ::ValueMapper,
)

private fun InvokeActionRunner(
    context: ScriptContext,
    command: Command,
    action: InvokeAction,
    valueMapper: ValueMapper,
): ActionResult {

    val result = try {
        function(context.instances[action.moduleName]!!, action.field)(action.args.mapNotNull(valueMapper))
    } catch (refusal: IllegalArgumentException) {
        return ActionResult.Failure(command, "invoke action was refused: ${refusal.message}")
    }

    return result.fold({ results ->
        ActionResult.Success(results)
    }) { error ->
        ActionResult.Failure(command, "invoke action returned an error", error)
    }
}

package io.github.charlietap.chasm.compiler.backend.dex.analysis

import io.github.charlietap.chasm.compiler.backend.dex.DexWorkerState
import io.github.charlietap.chasm.compiler.backend.dex.abi.FunctionSignature
import io.github.charlietap.chasm.compiler.backend.function.CallKind
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.LanePlan

internal class FunctionFacts(
    val plan: FunctionPlan,
    val callsDirectly: Boolean,
    val window: CallWindow,
    val lanes: LanePlan,
    val signature: FunctionSignature,
)

internal fun functionFacts(
    worker: DexWorkerState,
    plan: FunctionPlan,
): FunctionFacts {

    val calls = plan.calls

    return FunctionFacts(
        plan = plan,
        callsDirectly = calls.any(CallKind.Direct) || calls.any(CallKind.TypedIndirect) || calls.any(CallKind.TypedReference),
        window = analyzeCallWindow(worker, plan),
        lanes = worker.lanePlanner.plan(plan),
        signature = worker.functionSignature(plan.function.type),
    )
}

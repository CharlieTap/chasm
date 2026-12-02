package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.analysis.BoundsCheckStorage
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTableStorage
import io.github.charlietap.chasm.compiler.backend.analysis.form.InstructionFormStorage

@InternalChasmApi
class FunctionWorkspace {

    val forms = InstructionFormStorage()

    val table = InstructionTableStorage()

    val boundsChecks = BoundsCheckStorage()

    val calls = CallPlanStorage()
}

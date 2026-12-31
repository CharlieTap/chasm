package io.github.charlietap.chasm.executor.instantiator

import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.store.Store

@InternalChasmApi
typealias ParallelModuleCodeInstaller = suspend (
    Store,
    ModuleInstance,
    ParallelTaskExecutor,
) -> Result<Unit, ModuleTrapError>

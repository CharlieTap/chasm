package io.github.charlietap.chasm.corpus.engine

interface EngineStages {

    suspend fun <T> compile(block: suspend () -> T): T

    fun <T> input(block: () -> T): T

    fun <T> load(block: () -> T): T
}

package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.atomic.AtomicInteger

internal class ForeignClassException(
    val className: String,
) : RuntimeException("class $className of the module is missing from the input, does not link, or is defined by another class loader")

internal interface ClassResolver {

    fun resolve(
        name: String,
        loader: ClassLoader,
    ): Class<*>
}

internal class OwnedClassResolver : ClassResolver {

    override fun resolve(
        name: String,
        loader: ClassLoader,
    ): Class<*> {

        val resolved = try {
            Class.forName(name, false, loader)
        } catch (_: ClassNotFoundException) {
            throw ForeignClassException(name)
        } catch (_: LinkageError) {
            throw ForeignClassException(name)
        }
        if (resolved.classLoader !== loader) {
            throw ForeignClassException(name)
        }

        return resolved
    }
}

internal class LoaderClassResolver : ClassResolver {

    override fun resolve(
        name: String,
        loader: ClassLoader,
    ): Class<*> {
        return Class.forName(name, false, loader)
    }
}

internal interface CodeClassInitializer {

    suspend fun initialize(
        loader: ClassLoader,
        classes: List<String>,
        resolver: ClassResolver,
    )
}

internal class SharedCodeClassInitializer : CodeClassInitializer {

    override suspend fun initialize(
        loader: ClassLoader,
        classes: List<String>,
        resolver: ClassResolver,
    ) {
        shared.initialize(loader, classes, resolver)
    }

    private companion object {
        val shared: CodeClassInitializer by lazy {
            ParallelCodeClassInitializer(CallerParticipatingParallelTaskExecutor(Dispatchers.Default, MAXIMUM_WORKERS))
        }
    }
}

internal class ParallelCodeClassInitializer(
    private val executor: ParallelTaskExecutor,
) : CodeClassInitializer {

    override suspend fun initialize(
        loader: ClassLoader,
        classes: List<String>,
        resolver: ClassResolver,
    ) {
        forEachInParallel(classes) { name -> val _ = resolver.resolve(name, loader) }
        forEachInParallel(classes) { name -> Class.forName(name, true, loader) }
    }

    private suspend fun forEachInParallel(
        classes: List<String>,
        action: (String) -> Unit,
    ) {

        val next = AtomicInteger()
        val worker: ParallelTaskScope.() -> Unit = {
            while (true) {
                val index = next.getAndIncrement()
                if (index >= classes.size) {
                    break
                }
                ensureActive()
                action(classes[index])
            }
        }

        val workers = (classes.size / CLASSES_PER_WORKER).coerceIn(1, MAXIMUM_WORKERS)
        executor.execute(List(workers) { worker })
    }
}

private const val CLASSES_PER_WORKER = 4

private const val MAXIMUM_WORKERS = 4

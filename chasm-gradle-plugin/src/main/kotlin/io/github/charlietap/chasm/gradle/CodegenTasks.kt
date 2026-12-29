package io.github.charlietap.chasm.gradle

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider

internal fun registerCodegenTask(
    project: Project,
    module: WasmModule,
    sourceSetName: String,
    classpath: Provider<out Configuration>,
): TaskProvider<CodegenTask> {
    val capitalizedSourceName = sourceSetName.replaceFirstChar { it.uppercase() }
    return project.tasks.register("codegenModule$capitalizedSourceName${module.name}", CodegenTask::class.java) { task ->
        task.group = "chasm"
        task.description = "Generates a typesafe Kotlin interface from a Wasm binary"

        task.workerClasspath.from(classpath)
        task.binary.set(module.binary)
        task.allocator.set(module.allocator)
        task.interfaceName.set(module.name)
        task.packageName.set(module.packageName)
        task.interfaceVisibility.set(module.interfaceVisibility)
        task.generateTypesafeGlobalProperties.set(module.generateTypesafeGlobalProperties)
        task.generateTypesafeMemoryProperties.set(module.generateTypesafeMemoryProperties)
        task.wasi.set(module.wasi)
        task.stacktraces.set(module.stacktraces)
        task.initializers.set(module.initializers)
        task.exportFunctions.set(module.exportFunctions)
        task.importFunctions.set(module.importFunctions)
        task.ignoredExports.set(module.ignoredExports)
        task.outputDirectory.set(project.layout.buildDirectory.dir("generated/kotlin/$sourceSetName/${module.name}"))
    }
}

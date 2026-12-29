package io.github.charlietap.chasm.gradle

import io.github.charlietap.chasm.chasm_gradle_plugin.BuildConfig
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation.Companion.MAIN_COMPILATION_NAME
import kotlin.jvm.java

class ChasmPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val extension = project.extensions.create("chasm", ChasmExtension::class.java, project.objects)
        val workerClasspath = createWorkerClasspathConfiguration(project)

        project.pluginManager.withPlugin(KOTLIN_MULTIPLATFORM_PLUGIN_ID) {
            val multiplatform = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            val commonMain = multiplatform.sourceSets.getByName(COMMON_MAIN_SOURCE_SET_NAME)
            extension.modules.configureEach { module ->
                addRuntime(
                    project = project,
                    module = module,
                    apiConfigurationName = commonMain.apiConfigurationName,
                    implementationConfigurationName = commonMain.implementationConfigurationName,
                )
                val task = registerCodegenTask(
                    project = project,
                    module = module,
                    sourceSetName = COMMON_MAIN_SOURCE_SET_NAME,
                    classpath = workerClasspath,
                )
                commonMain.kotlin.srcDir(task.flatMap(CodegenTask::outputDirectory))
            }
        }

        project.pluginManager.withPlugin(KOTLIN_JVM_PLUGIN_ID) {
            val kotlin = project.extensions.getByType(KotlinJvmProjectExtension::class.java)
            val mainCompilation = kotlin.target.compilations.getByName(MAIN_COMPILATION_NAME)

            extension.modules.configureEach { module ->
                addRuntime(
                    project = project,
                    module = module,
                    apiConfigurationName = API_CONFIGURATION_NAME,
                    implementationConfigurationName = IMPLEMENTATION_CONFIGURATION_NAME,
                )
                val task = registerCodegenTask(
                    project = project,
                    module = module,
                    sourceSetName = MAIN_COMPILATION_NAME,
                    classpath = workerClasspath,
                )
                mainCompilation.defaultSourceSet.kotlin.srcDir(task.flatMap(CodegenTask::outputDirectory))
            }
        }

        project.pluginManager.withPlugin(ANDROID_BASE_PLUGIN_ID) {
            extension.modules.configureEach { module ->
                addRuntime(
                    project = project,
                    module = module,
                    apiConfigurationName = API_CONFIGURATION_NAME,
                    implementationConfigurationName = IMPLEMENTATION_CONFIGURATION_NAME,
                )
            }
            configureAndroid(project, extension, workerClasspath)
        }
    }

    private fun createWorkerClasspathConfiguration(project: Project): Provider<out Configuration> {
        val dependencies = project.configurations.dependencyScope(WORKER_DEPENDENCIES_CONFIGURATION_NAME) { configuration ->
            configuration.description = "Dependencies for the Chasm codegen worker"
        }
        project.dependencies.add(dependencies.name, BuildConfig.TOOLING_BINDGEN_DEPENDENCY)
        project.dependencies.add(dependencies.name, resolveKotlinPoetNotation())

        return project.configurations.resolvable(WORKER_CLASSPATH_CONFIGURATION_NAME) { configuration ->
            configuration.description = "Classpath for the Chasm codegen worker"
            configuration.extendsFrom(dependencies.get())
            configuration.attributes { attributes ->
                attributes.attribute(
                    Usage.USAGE_ATTRIBUTE,
                    project.objects.named(Usage::class.java, Usage.JAVA_RUNTIME),
                )
                attributes.attribute(
                    Category.CATEGORY_ATTRIBUTE,
                    project.objects.named(Category::class.java, Category.LIBRARY),
                )
            }
        }
    }

    private fun addRuntime(
        project: Project,
        module: WasmModule,
        apiConfigurationName: String,
        implementationConfigurationName: String,
    ) {

        val isPublic = module.interfaceVisibility.map { visibility -> visibility == InterfaceVisibility.PUBLIC }
        val exposesMemory = isPublic.zip(module.generateTypesafeMemoryProperties) { public, memory -> public && memory }
        val exposesWasi = isPublic.zip(module.wasi) { public, wasi -> public && wasi is WasiLinking.Automatic }

        val bindgen = BuildConfig.BINDGEN_DEPENDENCY
        val system1 = BuildConfig.WASI_PREVIEW1_DEPENDENCY

        project.dependencies.addProvider(apiConfigurationName, exposesMemory.filter { exposed -> exposed }.map { bindgen })
        project.dependencies.addProvider(implementationConfigurationName, exposesMemory.filter { exposed -> !exposed }.map { bindgen })
        project.dependencies.addProvider(apiConfigurationName, exposesWasi.filter { exposed -> exposed }.map { system1 })
    }

    private fun resolveKotlinPoetNotation(): String {
        return BuildConfig.KOTLIN_POET_DEPENDENCY
    }

    private companion object {
        private const val KOTLIN_MULTIPLATFORM_PLUGIN_ID = "org.jetbrains.kotlin.multiplatform"
        private const val KOTLIN_JVM_PLUGIN_ID = "org.jetbrains.kotlin.jvm"
        private const val ANDROID_BASE_PLUGIN_ID = "com.android.base"
        private const val COMMON_MAIN_SOURCE_SET_NAME = "commonMain"
        private const val API_CONFIGURATION_NAME = "api"
        private const val IMPLEMENTATION_CONFIGURATION_NAME = "implementation"
        private const val WORKER_DEPENDENCIES_CONFIGURATION_NAME = "chasmCodegenWorkerDependencies"
        private const val WORKER_CLASSPATH_CONFIGURATION_NAME = "chasmCodegenWorkerClasspath"
    }
}

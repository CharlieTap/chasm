package io.github.charlietap.chasm.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlin.io.path.createTempDirectory
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChasmPluginFunctionalTest {

    @Test
    fun `plugin metadata declares compatibility without runtime dependencies`() {
        assertTrue(
            Files.isRegularFile(pluginModuleMetadata),
            "Missing Gradle module metadata at $pluginModuleMetadata",
        )
        val moduleContent = Files.readString(pluginModuleMetadata)
        assertContains(
            moduleContent,
            "\"org.gradle.plugin.api-version\": \"$minimumGradleVersion\"",
        )
        assertFalse(
            moduleContent.contains("\"dependencies\""),
            "Gradle module metadata must not publish codegen dependencies",
        )
        assertTrue(Files.isRegularFile(pluginPom), "Missing Maven POM at $pluginPom")
        assertFalse(
            Files.readString(pluginPom).contains("<dependencies>"),
            "The Gradle plugin must not publish codegen dependencies on its runtime classpath",
        )
    }

    @Test
    fun `plugin loads without Kotlin or Android on supported Gradle versions`() {
        testedGradleVersions.forEach { gradleVersion ->
            val project = project(
                build = """
                    plugins {
                        id("$pluginId")
                    }
                """,
            )

            project.build("help", gradleVersion = gradleVersion)
        }
    }

    @Test
    fun `JVM and multiplatform tasks are registered when Chasm is applied first`() {
        val jvmProject = project(
            build = """
                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.jvm")
                }

                chasm {
                    modules.create("JvmService") {
                        packageName.set("test.chasm")
                    }
                    modules.create("OtherJvmService") {
                        packageName.set("test.chasm")
                    }
                }
            """,
        )
        val jvmResult = jvmProject.build("compileKotlin", "--configuration-cache")
        assertContains(jvmResult.output, "codegenModuleMainJvmService")
        assertContains(jvmResult.output, "codegenModuleMainOtherJvmService")
        jvmProject.assertGenerated("main", "JvmService")
        jvmProject.assertGenerated("main", "OtherJvmService")

        val multiplatformProject = project(
            build = """
                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.multiplatform")
                }

                kotlin {
                    jvm()
                }

                chasm {
                    modules.create("CommonService") {
                        packageName.set("test.chasm")
                    }
                }
            """,
        )
        val multiplatformResult = multiplatformProject.build("codegenModuleCommonMainCommonService")
        assertContains(multiplatformResult.output, "codegenModuleCommonMainCommonService")
    }

    @Test
    fun `web targets are supported with WASI linking`() {
        val project = project(
            build = """
                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.multiplatform")
                }

                chasm {
                    modules.create("WebService") {
                        packageName.set("test.chasm")
                    }
                }

                kotlin {
                    js()
                    wasmJs()
                }
            """,
            binary = WASI_PREVIEW1_WASM_MODULE,
        )

        project.build("codegenModuleCommonMainWebService")

        assertContains(
            project.readGenerated("commonMain", "WebService", "WebServiceImpl.kt"),
            "wasiConfig: WasiConfig = WasiConfig()",
        )
    }

    @Test
    fun `WASI linking supports configuration cache and isolated projects`() {
        val project = wasiMultiplatformProject()
        val arguments = arrayOf(
            ":consumer:codegenModuleCommonMainWasiService",
            "--configuration-cache",
            "--isolated-projects",
            "-Dorg.gradle.isolated-projects.diagnostics=true",
        )

        project.build(*arguments)
        val reused = project.build(*arguments)

        assertContains(reused.output, "Configuration cache entry reused.")
    }

    @Test
    fun `WASI linking supports configuration on demand`() {
        val project = wasiMultiplatformProject(
            unrelatedBuild = """
                error("Unrelated project was configured")
            """,
        )

        project.build(
            ":consumer:codegenModuleCommonMainWasiService",
            "--configure-on-demand",
        )
    }

    @Test
    fun `the runtime is an implementation dependency of an internal interface`() {
        val project = jvmProject(
            settings = """
                generateTypesafeMemoryProperties.set(true)
            """,
        )

        val api = project.build("dependencies", "--configuration=api").output
        val implementation = project.build("dependencies", "--configuration=implementation").output

        assertFalse(api.contains(bindgenDependency))
        assertFalse(api.contains(wasiPreview1Dependency))
        assertContains(implementation, bindgenDependency)
    }

    @Test
    fun `the runtime is an api dependency of a public interface with memory`() {
        val project = jvmProject(
            settings = """
                interfaceVisibility.set(InterfaceVisibility.PUBLIC)
                generateTypesafeMemoryProperties.set(true)
                wasi.set(WasiLinking.Disabled)
            """,
        )

        val api = project.build("dependencies", "--configuration=api").output
        val implementation = project.build("dependencies", "--configuration=implementation").output

        assertContains(api, bindgenDependency)
        assertFalse(api.contains(wasiPreview1Dependency))
        assertFalse(implementation.contains(bindgenDependency))
    }

    @Test
    fun `WASI is an api dependency of a public interface that links it`() {
        val project = jvmProject(
            settings = """
                interfaceVisibility.set(InterfaceVisibility.PUBLIC)
            """,
        )

        val api = project.build("dependencies", "--configuration=api").output
        val implementation = project.build("dependencies", "--configuration=implementation").output

        assertContains(api, wasiPreview1Dependency)
        assertFalse(api.contains(bindgenDependency))
        assertContains(implementation, bindgenDependency)
    }

    @Test
    fun `every published multiplatform target is accepted`() {
        val project = project(
            gradleProperties = "kotlin.native.ignoreDisabledTargets=true",
            build = """
                import io.github.charlietap.chasm.gradle.InterfaceVisibility

                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.multiplatform")
                }

                kotlin {
                    jvm()
                    js()
                    wasmJs()
                    linuxX64()
                    linuxArm64()
                    macosArm64()
                    iosArm64()
                    iosSimulatorArm64()
                    mingwX64()
                }

                chasm {
                    modules.create("EveryTargetService") {
                        packageName.set("test.chasm")
                        interfaceVisibility.set(InterfaceVisibility.PUBLIC)
                    }
                }
            """,
        )

        val api = project.build("dependencies", "--configuration=commonMainApi", gradleVersion = "9.7.1").output
        val implementation = project.build("dependencies", "--configuration=commonMainImplementation", gradleVersion = "9.7.1").output

        assertContains(api, wasiPreview1Dependency)
        assertContains(implementation, bindgenDependency)
    }

    @Test
    fun `module setting change invalidates generated output`() {
        fun build(changing: String) = """
            import io.github.charlietap.chasm.gradle.InterfaceVisibility
            import io.github.charlietap.chasm.gradle.WasiLinking

            plugins {
                id("$pluginId")
                id("org.jetbrains.kotlin.jvm")
            }

            chasm {
                modules.create("StableService") {
                    packageName.set("test.chasm")
                }
                modules.create("ChangingService") {
                    packageName.set("test.chasm")
                    $changing
                }
            }
        """
        val project = project(build = build(""), binary = WASI_PREVIEW1_WASM_MODULE)
        val tasks = arrayOf("codegenModuleMainStableService", "codegenModuleMainChangingService", "--configuration-cache")

        project.build(*tasks)

        listOf(
            "interfaceVisibility.set(InterfaceVisibility.PUBLIC)" to "public suspend fun changingService(",
            "stacktraces.set(true)" to "stacktraces = true",
            "wasi.set(WasiLinking.Disabled)" to "FunctionImport(\"wasi_snapshot_preview1\"",
            "generateTypesafeMemoryProperties.set(true)" to "override val memory",
        ).forEach { (setting, generated) ->

            project.write("build.gradle.kts", build(setting))
            val changed = project.build(*tasks)

            assertEquals(TaskOutcome.UP_TO_DATE, changed.task(":codegenModuleMainStableService")?.outcome)
            assertEquals(TaskOutcome.SUCCESS, changed.task(":codegenModuleMainChangingService")?.outcome)
            assertContains(project.readGenerated("main", "ChangingService", "ChangingServiceImpl.kt"), generated)
        }
    }

    @Test
    fun `exports and imports blocks reach the codegen task`() {
        val project = jvmProject(
            settings = """
                exports {
                    function("answer") {
                        intReturnType()
                    }
                }
                imports {
                    function("record", module = "env") {
                        intParam("event")
                    }
                }
            """,
            binary = RICH_WASM_MODULE,
        )

        project.build("codegenModuleMainJvmService")

        val generated = project.readGenerated("main", "JvmService", "JvmService.kt")
        assertContains(generated, "fun answer(): Int")
        assertContains(generated, "fun record(event: Int)")
    }

    @Test
    fun `package change removes the previously generated sources`() {
        fun build(packageName: String) = """
            plugins {
                id("$pluginId")
                id("org.jetbrains.kotlin.jvm")
            }

            chasm {
                modules.create("MovingService") {
                    packageName.set("$packageName")
                }
            }
        """
        val project = project(build = build("test.chasm"))
        val task = "codegenModuleMainMovingService"

        project.build(task, "--configuration-cache")
        project.write("build.gradle.kts", build("test.moved"))
        project.build(task, "--configuration-cache")

        assertEquals(
            listOf("test/moved/MovingService.kt", "test/moved/MovingServiceImpl.kt"),
            project.generatedFiles("main", "MovingService"),
        )
    }

    @Test
    fun `WASI linking without matching imports leaves out the WASI parameter`() {
        val project = jvmProject()

        project.build("codegenModuleMainJvmService")

        val generated = project.readGenerated("main", "JvmService", "JvmServiceImpl.kt")
        assertFalse(generated.contains("WasiConfig"))
    }

    @Test
    fun `generated bindings compile and run`() {
        val project = project(
            build = """
                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.jvm")
                    application
                }

                application {
                    mainClass.set("test.consumer.MainKt")
                }

                chasm {
                    modules.create("CounterModule") {
                        binary.set(layout.projectDirectory.file("src/main/wasm/rich.wasm"))
                        packageName.set("test.generated")
                        initializers.set(linkedSetOf("initialize", "start", "finish"))
                        generateTypesafeGlobalProperties.set(true)
                        generateTypesafeMemoryProperties.set(true)
                        imports {
                            function("record") {
                                intParam("event")
                            }
                        }
                    }
                }
            """,
        )
        project.writeBytes("src/main/wasm/rich.wasm", RICH_WASM_MODULE)
        project.writeBytes("src/main/resources/module.wasm", RICH_WASM_MODULE)
        project.write(
            "src/main/kotlin/test/consumer/Main.kt",
            """
                package test.consumer

                import test.generated.CounterModule
                import test.generated.counterModule

                internal class Recorder : CounterModule.Imports {

                    val events = mutableListOf<Int>()

                    context(instance: CounterModule)
                    override fun record(event: Int) {
                        instance.memory.writeInt(0, event)
                        events += event
                    }
                }

                suspend fun main() {
                    val binary = requireNotNull(Recorder::class.java.getResourceAsStream("/module.wasm")).readBytes()
                    val recorder = Recorder()
                    val counter = counterModule(binary, recorder)
                    check(recorder.events == listOf(1, 2, 3))
                    check(counter.memory.readInt(0) == 3)
                    check(counter.answer() == 16)
                    counter.counter = 21
                    check(counter.answer() == 21)
                    println("COUNTER_OK")
                }
            """,
        )

        val result = project.build("run")

        assertContains(result.output, "COUNTER_OK")
    }

    @Test
    fun `generated bindings link WASI and run`() {
        val project = project(
            build = """
                import io.github.charlietap.chasm.gradle.WasiLinking

                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.jvm")
                    application
                }

                application {
                    mainClass.set("test.consumer.MainKt")
                }

                chasm {
                    modules.create("WasiModule") {
                        packageName.set("test.generated")
                        wasi.set(WasiLinking.Automatic(generateExitCode = true))
                    }
                }
            """,
            binary = WASI_PREVIEW1_WASM_MODULE,
        )
        project.writeBytes("src/main/resources/module.wasm", WASI_PREVIEW1_WASM_MODULE)
        project.write(
            "src/main/kotlin/test/consumer/Main.kt",
            """
                package test.consumer

                import io.github.charlietap.chasm.system1.WasiConfig
                import io.github.charlietap.chasm.system1.WasiOutput
                import io.github.charlietap.chasm.system1.WasiPipe
                import test.generated.WasiModule
                import test.generated.wasiModule

                suspend fun main() {
                    val binary = requireNotNull(WasiModule::class.java.getResourceAsStream("/module.wasm")).readBytes()
                    val output = WasiPipe()
                    val module = wasiModule(binary, WasiConfig(stdout = WasiOutput.Pipe(output)))

                    check(module.write() == 0)
                    val bytes = ByteArray(16)
                    val count = output.tryRead(bytes)
                    check(bytes.decodeToString(0, count) == "hello")

                    check(module.exitCode == null)
                    check(runCatching { module.terminate() }.isFailure)
                    check(module.exitCode == 7)
                    println("WASI_OK")
                }
            """,
        )

        val result = project.build("run")

        assertContains(result.output, "WASI_OK")
    }

    @Test
    fun `complete codegen surface compiles`() {
        val project = project(
            build = """
                import io.github.charlietap.chasm.gradle.ExportedAllocator
                import io.github.charlietap.chasm.gradle.StringEncodingStrategy

                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.jvm")
                }

                chasm {
                    modules.create("FullSurfaceService") {
                        packageName.set("test.chasm")
                        allocator.set(ExportedAllocator("alloc", "free"))
                        generateTypesafeGlobalProperties.set(true)
                        generateTypesafeMemoryProperties.set(true)
                        exports {
                            function("pointer_string_param") {
                                stringParam("value", StringEncodingStrategy.POINTER_AND_LENGTH)
                            }
                            function("length_prefixed_string_param") {
                                stringParam("value", StringEncodingStrategy.LENGTH_PREFIXED)
                            }
                            function("null_terminated_string_param") {
                                stringParam("value", StringEncodingStrategy.NULL_TERMINATED)
                            }
                            function("packed_string_param") {
                                stringParam("value", StringEncodingStrategy.PACKED_POINTER_AND_LENGTH)
                            }
                            function("free_string_param") {
                                stringParam(
                                    "value",
                                    StringEncodingStrategy.POINTER_AND_LENGTH,
                                    freeAfterCall = true,
                                )
                            }
                            function("pointer_string_return") {
                                stringReturnType(StringEncodingStrategy.POINTER_AND_LENGTH)
                            }
                            function("length_prefixed_string_return") {
                                stringReturnType(StringEncodingStrategy.LENGTH_PREFIXED)
                            }
                            function("null_terminated_string_return") {
                                stringReturnType(StringEncodingStrategy.NULL_TERMINATED)
                            }
                            function("packed_string_return") {
                                stringReturnType(StringEncodingStrategy.PACKED_POINTER_AND_LENGTH)
                            }
                            function("reference_identity") {
                                referenceParam("value")
                                referenceReturnType()
                            }
                        }
                    }
                }
            """,
            binary = FULL_SURFACE_WASM_MODULE,
        )

        project.build("compileKotlin")

        val generated = project.readGenerated("main", "FullSurfaceService", "FullSurfaceService.kt")
        assertContains(generated, "fun referenceIdentity(`value`: Any?): Any?")
    }

    @Test
    fun `private implementation cannot be called from consumer source`() {
        val project = project(
            build = """
                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.jvm")
                }

                chasm {
                    modules.create("HiddenService") {
                        packageName.set("test.chasm")
                    }
                }
            """,
        )
        project.write(
            "src/main/kotlin/test/consumer/Consumer.kt",
            """
                package test.consumer

                import test.chasm.HiddenServiceImpl

                fun construct(binary: ByteArray) = HiddenServiceImpl(binary)
            """,
        )

        val result = project.buildAndFail("compileKotlin")

        assertContains(
            project.readGenerated("main", "HiddenService", "HiddenServiceImpl.kt"),
            "private class HiddenServiceImpl(",
        )
        assertContains(result.output, "HiddenServiceImpl")
        assertContains(result.output, "private")
    }

    @Test
    fun `a public interface can be used from another project`() {
        val directory = createTempDirectory("chasm-gradle-plugin-test")
        directory.write(
            "settings.gradle.kts",
            settings(includedProjects = listOf(":producer", ":consumer")),
        )
        directory.write(
            "build.gradle.kts",
            """
                plugins {
                    id("$pluginId") apply false
                    id("org.jetbrains.kotlin.jvm") apply false
                }
            """,
        )

        Files.createDirectories(directory.resolve("producer/src/main/wasm"))
        Files.write(directory.resolve("producer/src/main/wasm/module.wasm"), WASI_PREVIEW1_WASM_MODULE)
        directory.write(
            "producer/build.gradle.kts",
            """
                import io.github.charlietap.chasm.gradle.InterfaceVisibility

                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.jvm")
                    `java-library`
                }

                chasm {
                    modules.create("PublicModule") {
                        packageName.set("test.generated")
                        interfaceVisibility.set(InterfaceVisibility.PUBLIC)
                        generateTypesafeMemoryProperties.set(true)
                    }
                }
            """,
        )

        Files.createDirectories(directory.resolve("consumer"))
        directory.write(
            "consumer/build.gradle.kts",
            """
                plugins {
                    id("org.jetbrains.kotlin.jvm")
                }

                dependencies {
                    implementation(project(":producer"))
                }
            """,
        )
        directory.write(
            "consumer/src/main/kotlin/test/consumer/Consumer.kt",
            """
                package test.consumer

                import io.github.charlietap.chasm.bindgen.Memory
                import io.github.charlietap.chasm.system1.WasiConfig
                import test.generated.publicModule

                suspend fun memory(binary: ByteArray): Memory = publicModule(binary, WasiConfig()).memory
            """,
        )
        val project = FunctionalProject(directory, WarningMode.FAIL)

        project.build(":consumer:compileKotlin")
    }

    @Test
    fun `configuration cache is reused with configured modules`() {
        val project = project(
            build = """
                plugins {
                    id("org.jetbrains.kotlin.jvm")
                    id("$pluginId")
                }

                chasm {
                    modules.create("CachedService") {
                        packageName.set("test.chasm")
                    }
                }
            """,
        )

        project.build("compileKotlin", "--configuration-cache")
        project.deleteGenerated("main", "CachedService")
        val reused = project.build("compileKotlin", "--configuration-cache")

        assertContains(reused.output, "Configuration cache entry reused.")
        assertContains(reused.output, "codegenModuleMainCachedService")
        project.assertGenerated("main", "CachedService")
    }

    @Test
    fun `Android selects the multiplatform coordinates`() {
        val project = androidProject(
            androidPluginId = "com.android.library",
            moduleName = "AndroidService",
            compileSdk = currentCompileSdk,
            settings = """
                interfaceVisibility.set(InterfaceVisibility.PUBLIC)
            """,
        )

        val api = project.build("dependencies", "--configuration=api").output
        val implementation = project.build("dependencies", "--configuration=implementation").output

        assertContains(api, wasiPreview1Dependency)
        assertContains(implementation, bindgenDependency)
    }

    @Test
    fun `current AGP 9 registers generated Kotlin sources on supported Gradle versions`() {
        testedAgpGradleVersions.forEach { gradleVersion ->
            val project = androidProject(
                androidPluginId = "com.android.library",
                moduleName = "AndroidService",
                compileSdk = currentCompileSdk,
            )

            val result = project.build("tasks", "--group=chasm", gradleVersion = gradleVersion)
            assertContains(result.output, "codegenModuleDebugAndroidService")
            assertContains(result.output, "codegenModuleReleaseAndroidService")
        }
    }

    @Test
    fun `AGP 9 application library and test plugins are supported`() {
        listOf(
            "com.android.application" to "ApplicationService",
            "com.android.library" to "LibraryService",
        ).forEach { (androidPluginId, moduleName) ->
            val project = androidProject(
                androidPluginId = androidPluginId,
                moduleName = moduleName,
                compileSdk = currentCompileSdk,
            )

            val result = project.build("tasks", "--group=chasm")
            assertContains(result.output, "codegenModuleDebug$moduleName")
        }

        val testProject = androidTestProject()
        val testResult = testProject.build(":test:tasks", "--group=chasm")
        assertContains(testResult.output, "codegenModuleDebugTestService")
    }

    @Test
    fun `minimum AGP 9 API remains supported`() {
        val project = androidProject(
            androidPluginId = "com.android.library",
            moduleName = "MinimumAgpService",
            compileSdk = minimumAgpCompileSdk,
            minimumAgp = true,
        )

        val result = project.build(
            "tasks",
            "--group=chasm",
            gradleVersion = minimumAgpGradleVersion,
        )
        assertContains(result.output, "codegenModuleDebugMinimumAgpService")
        assertContains(result.output, "codegenModuleReleaseMinimumAgpService")
    }

    @Test
    fun `AGP 9 Kotlin multiplatform library is supported`() {
        val project = project(
            build = """
                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.multiplatform")
                    id("com.android.kotlin.multiplatform.library")
                }

                kotlin {
                    jvm()
                    android {
                        namespace = "test.chasm"
                        compileSdk = $currentCompileSdk
                        minSdk = $currentMinSdk
                    }
                }

                chasm {
                    modules.create("KmpAndroidService") {
                        packageName.set("test.chasm")
                    }
                }
            """,
            gradleProperties = """
                android.builtInKotlin=true
                android.newDsl=true
            """,
            warningMode = WarningMode.KNOWN_AGP_DEPRECATION,
        )

        val result = project.build("tasks", "--group=chasm")
        assertContains(result.output, "codegenModuleCommonMainKmpAndroidService")
    }

    private fun jvmProject(
        settings: String = "",
        binary: ByteArray = MINIMAL_WASM_MODULE,
    ): FunctionalProject {
        return project(
            build = """
                import io.github.charlietap.chasm.gradle.InterfaceVisibility
                import io.github.charlietap.chasm.gradle.WasiLinking

                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.jvm")
                }

                chasm {
                    modules.create("JvmService") {
                        packageName.set("test.chasm")
                        $settings
                    }
                }
            """,
            binary = binary,
        )
    }

    private fun project(
        build: String,
        gradleProperties: String? = null,
        minimumAgp: Boolean = false,
        warningMode: WarningMode = WarningMode.FAIL,
        binary: ByteArray = MINIMAL_WASM_MODULE,
    ): FunctionalProject {
        val directory = createTempDirectory("chasm-gradle-plugin-test")
        directory.write("settings.gradle.kts", settings(minimumAgp = minimumAgp))
        directory.write("build.gradle.kts", build)
        Files.createDirectories(directory.resolve("src/main/wasm"))
        Files.write(directory.resolve("src/main/wasm/module.wasm"), binary)
        gradleProperties?.let { directory.write("gradle.properties", it) }
        return FunctionalProject(
            directory = directory,
            warningMode = warningMode,
        )
    }

    private fun wasiMultiplatformProject(unrelatedBuild: String = ""): FunctionalProject {
        val directory = createTempDirectory("chasm-gradle-plugin-wasi-test")
        directory.write(
            "settings.gradle.kts",
            settings(includedProjects = listOf(":consumer", ":unrelated")),
        )
        directory.write("build.gradle.kts", "")
        Files.createDirectories(directory.resolve("consumer/src/main/wasm"))
        Files.write(directory.resolve("consumer/src/main/wasm/module.wasm"), MINIMAL_WASM_MODULE)
        directory.write(
            "consumer/build.gradle.kts",
            """
                plugins {
                    id("$pluginId")
                    id("org.jetbrains.kotlin.multiplatform")
                }

                kotlin {
                    jvm()
                }

                chasm {
                    modules.create("WasiService") {
                        packageName.set("test.chasm")
                    }
                }
            """,
        )
        Files.createDirectories(directory.resolve("unrelated"))
        directory.write("unrelated/build.gradle.kts", unrelatedBuild)
        return FunctionalProject(
            directory = directory,
            warningMode = WarningMode.FAIL,
        )
    }

    private fun androidProject(
        androidPluginId: String,
        moduleName: String,
        compileSdk: Int,
        minimumAgp: Boolean = false,
        settings: String = "",
    ): FunctionalProject {
        return project(
            build = """
                import io.github.charlietap.chasm.gradle.InterfaceVisibility

                plugins {
                    id("$pluginId")
                    id("$androidPluginId")
                }

                android {
                    namespace = "test.chasm"
                    compileSdk = $compileSdk
                }

                chasm {
                    modules.create("$moduleName") {
                        packageName.set("test.chasm")
                        $settings
                    }
                }
            """,
            gradleProperties = """
                android.builtInKotlin=true
                android.newDsl=true
            """,
            minimumAgp = minimumAgp,
            warningMode = WarningMode.KNOWN_AGP_DEPRECATION,
        )
    }

    private fun androidTestProject(): FunctionalProject {
        val directory = createTempDirectory("chasm-gradle-plugin-test")
        directory.write("settings.gradle.kts", settings(includedProjects = listOf(":app", ":test")))
        directory.write("build.gradle.kts", "")
        Files.createDirectories(directory.resolve("app"))
        directory.write(
            "app/build.gradle.kts",
            """
                plugins {
                    id("com.android.application")
                }

                android {
                    namespace = "test.chasm.app"
                    compileSdk = $currentCompileSdk
                }
            """,
        )
        Files.createDirectories(directory.resolve("test"))
        directory.write(
            "test/build.gradle.kts",
            """
                plugins {
                    id("$pluginId")
                    id("com.android.test")
                }

                android {
                    namespace = "test.chasm.test"
                    compileSdk = $currentCompileSdk
                    targetProjectPath = ":app"
                }

                chasm {
                    modules.create("TestService") {
                        packageName.set("test.chasm")
                    }
                }
            """,
        )
        directory.write(
            "gradle.properties",
            """
                android.builtInKotlin=true
                android.newDsl=true
            """,
        )
        return FunctionalProject(
            directory = directory,
            warningMode = WarningMode.KNOWN_AGP_DEPRECATION,
        )
    }

    private fun settings(
        minimumAgp: Boolean = false,
        includedProjects: List<String> = emptyList(),
    ): String {
        val agpVersion = if (minimumAgp) minimumAgpPluginVersion else androidPluginVersion
        return """
            import org.gradle.api.initialization.resolve.RepositoriesMode
            import org.gradle.util.GradleVersion

            pluginManagement {
                repositories {
                    maven {
                        url = uri("$pluginRepository")
                        metadataSources {
                            mavenPom()
                            artifact()
                        }
                    }
                    gradlePluginPortal()
                    google()
                    mavenCentral()
                }
                plugins {
                    id("$pluginId") version "$pluginVersion"
                    id("org.jetbrains.kotlin.jvm") version "$kotlinPluginVersion"
                    id("org.jetbrains.kotlin.multiplatform") version "$kotlinPluginVersion"
                    id("com.android.application") version "$agpVersion"
                    id("com.android.library") version "$agpVersion"
                    id("com.android.test") version "$agpVersion"
                    id("com.android.kotlin.multiplatform.library") version "$agpVersion"
                }
            }

            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    maven {
                        url = uri("$functionalTestRepository")
                        metadataSources {
                            gradleMetadata()
                            mavenPom()
                            artifact()
                        }
                    }
                    google()
                    mavenCentral()
                }
            }

            if (GradleVersion.current() >= GradleVersion.version("9.6")) {
                enableFeaturePreview("NO_IMPLICIT_LOOKUP_IN_PARENT_PROJECTS")
            }

            rootProject.name = "chasm-plugin-test"
            ${includedProjects.joinToString("\n") { projectPath -> "include(\"$projectPath\")" }}
        """
    }

    private class FunctionalProject(
        private val directory: Path,
        private val warningMode: WarningMode,
    ) {
        fun build(
            vararg arguments: String,
            gradleVersion: String? = null,
        ): BuildResult {
            val runner = GradleRunner.create()
                .withProjectDir(directory.toFile())
                .withArguments(
                    *arguments,
                    "--stacktrace",
                    warningMode.argument,
                )

            gradleVersion?.let(runner::withGradleVersion)
            return runner.build().also { result ->
                if (warningMode == WarningMode.KNOWN_AGP_DEPRECATION) {
                    // AGP 9 calls setVisible; Gradle 9.8 now consistently reports it.
                    val unexpectedDeprecations = result.output.lineSequence()
                        .filter { it.contains("deprecat", ignoreCase = true) }
                        .filterNot { line ->
                            line.startsWith("The Configuration.setVisible(boolean) method has been deprecated.") ||
                                line.startsWith("Using incompatible Kotlin dependencies in scripts") ||
                                line.startsWith("Deprecated Gradle features were used") ||
                                line.trimStart().startsWith("at ")
                        }
                        .toList()
                    assertTrue(
                        unexpectedDeprecations.isEmpty(),
                        "Unexpected deprecations: ${unexpectedDeprecations.joinToString("\n")}",
                    )
                }
            }
        }

        fun buildAndFail(
            vararg arguments: String,
            gradleVersion: String? = null,
        ): BuildResult {
            val runner = GradleRunner.create()
                .withProjectDir(directory.toFile())
                .withArguments(
                    *arguments,
                    "--stacktrace",
                    warningMode.argument,
                )

            gradleVersion?.let(runner::withGradleVersion)
            return runner.buildAndFail()
        }

        fun write(relativePath: String, content: String) {
            val path = directory.resolve(relativePath)
            Files.createDirectories(requireNotNull(path.parent))
            Files.writeString(path, content.trimIndent())
        }

        fun writeBytes(relativePath: String, content: ByteArray) {
            val path = directory.resolve(relativePath)
            Files.createDirectories(requireNotNull(path.parent))
            Files.write(path, content)
        }

        fun assertGenerated(
            sourceSetName: String,
            moduleName: String,
        ) {
            val outputDirectory = directory.resolve("build/generated/kotlin/$sourceSetName/$moduleName")
            assertTrue(Files.isDirectory(outputDirectory), "Missing generated output directory $outputDirectory")
            Files.walk(outputDirectory).use { files ->
                assertTrue(
                    files.anyMatch(Files::isRegularFile),
                    "Missing generated source in $outputDirectory",
                )
            }
        }

        fun deleteGenerated(
            sourceSetName: String,
            moduleName: String,
        ) {
            val outputDirectory = directory.resolve("build/generated/kotlin/$sourceSetName/$moduleName")
            Files.walk(outputDirectory).use { files ->
                files.sorted(Comparator.reverseOrder()).forEach(Files::delete)
            }
        }

        fun generatedFiles(
            sourceSetName: String,
            moduleName: String,
        ): List<String> {
            val outputDirectory = directory.resolve("build/generated/kotlin/$sourceSetName/$moduleName")
            return Files.walk(outputDirectory).use { files ->
                files.filter(Files::isRegularFile)
                    .map { file -> outputDirectory.relativize(file).invariantSeparatorsPathString }
                    .sorted()
                    .toList()
            }
        }

        fun readGenerated(
            sourceSetName: String,
            moduleName: String,
            fileName: String,
        ): String {
            val path = directory.resolve(
                "build/generated/kotlin/$sourceSetName/$moduleName/test/chasm/$fileName",
            )
            return Files.readString(path)
        }
    }

    private enum class WarningMode(val argument: String) {
        FAIL("--warning-mode=fail"),
        KNOWN_AGP_DEPRECATION("--warning-mode=all"),
    }

    private companion object {
        val MINIMAL_WASM_MODULE = byteArrayOf(0, 97, 115, 109, 1, 0, 0, 0)

        // Imports record(i32); initializers record 1/2/3 and set counter to 10/+5/+1.
        // Exports mutable counter, memory, and answer() so construction and bindings run for real.
        val RICH_WASM_MODULE = byteArrayOf(
            0,
            97,
            115,
            109,
            1,
            0,
            0,
            0,
            1,
            12,
            3,
            96,
            1,
            127,
            0,
            96,
            0,
            0,
            96,
            0,
            1,
            127,
            2,
            14,
            1,
            3,
            101,
            110,
            118,
            6,
            114,
            101,
            99,
            111,
            114,
            100,
            0,
            0,
            3,
            5,
            4,
            1,
            1,
            1,
            2,
            5,
            3,
            1,
            0,
            1,
            6,
            6,
            1,
            127,
            1,
            65,
            0,
            11,
            7,
            59,
            6,
            6,
            109,
            101,
            109,
            111,
            114,
            121,
            2,
            0,
            7,
            99,
            111,
            117,
            110,
            116,
            101,
            114,
            3,
            0,
            10,
            105,
            110,
            105,
            116,
            105,
            97,
            108,
            105,
            122,
            101,
            0,
            1,
            5,
            115,
            116,
            97,
            114,
            116,
            0,
            2,
            6,
            102,
            105,
            110,
            105,
            115,
            104,
            0,
            3,
            6,
            97,
            110,
            115,
            119,
            101,
            114,
            0,
            4,
            10,
            45,
            4,
            10,
            0,
            65,
            1,
            16,
            0,
            65,
            10,
            36,
            0,
            11,
            13,
            0,
            65,
            2,
            16,
            0,
            35,
            0,
            65,
            5,
            106,
            36,
            0,
            11,
            13,
            0,
            65,
            3,
            16,
            0,
            35,
            0,
            65,
            1,
            106,
            36,
            0,
            11,
            4,
            0,
            35,
            0,
            11,
            0,
            28,
            4,
            110,
            97,
            109,
            101,
            1,
            9,
            1,
            0,
            6,
            114,
            101,
            99,
            111,
            114,
            100,
            7,
            10,
            1,
            0,
            7,
            99,
            111,
            117,
            110,
            116,
            101,
            114,
        )
        val FULL_SURFACE_WASM_MODULE = requireNotNull(
            ChasmPluginFunctionalTest::class.java.getResourceAsStream("/codegen/full-surface.wasm"),
        ).readBytes()
        val WASI_PREVIEW1_WASM_MODULE = requireNotNull(
            ChasmPluginFunctionalTest::class.java.getResourceAsStream("/codegen/wasi-preview1.wasm"),
        ).readBytes()
        val functionalTestRepository = requiredSystemProperty("chasm.functionalTest.repository")
        val pluginRepository = requiredSystemProperty("chasm.functionalTest.pluginRepository")
        val pluginPom = Path.of(requiredSystemProperty("chasm.functionalTest.pluginPom"))
        val pluginModuleMetadata = Path.of(
            requiredSystemProperty("chasm.functionalTest.pluginModuleMetadata"),
        )
        val pluginId = requiredSystemProperty("chasm.functionalTest.pluginId")
        val pluginVersion = requiredSystemProperty("chasm.functionalTest.pluginVersion")
        val wasiPreview1Dependency = requiredSystemProperty("chasm.functionalTest.wasiPreview1Dependency")
        val bindgenDependency = requiredSystemProperty("chasm.functionalTest.bindgenDependency")
        val kotlinPluginVersion = requiredSystemProperty("chasm.functionalTest.kotlinPluginVersion")
        val androidPluginVersion = requiredSystemProperty("chasm.functionalTest.androidPluginVersion")
        val minimumAgpPluginVersion = requiredSystemProperty("chasm.functionalTest.minimumAgpPluginVersion")
        val minimumGradleVersion = requiredSystemProperty("chasm.functionalTest.minimumGradleVersion")
        val minimumAgpGradleVersion = requiredSystemProperty("chasm.functionalTest.minimumAgpGradleVersion")
        val testedGradleVersions = requiredSystemProperty("chasm.functionalTest.testedGradleVersions").split(',')
        val testedAgpGradleVersions = requiredSystemProperty("chasm.functionalTest.testedAgpGradleVersions").split(',')
        val currentCompileSdk = requiredSystemProperty("chasm.functionalTest.compileSdk").toInt()
        val minimumAgpCompileSdk = requiredSystemProperty("chasm.functionalTest.minimumAgpCompileSdk").toInt()
        val currentMinSdk = requiredSystemProperty("chasm.functionalTest.minSdk").toInt()

        fun requiredSystemProperty(name: String): String {
            return requireNotNull(System.getProperty(name)) { "Missing system property $name" }
        }
    }
}

private fun Path.write(
    relativePath: String,
    content: String,
) {
    val path = resolve(relativePath)
    Files.createDirectories(requireNotNull(path.parent))
    Files.writeString(path, content.trimIndent())
}

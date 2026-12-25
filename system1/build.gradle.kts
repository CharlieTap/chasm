import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.konan.target.Family

plugins {
    alias(libs.plugins.conventions.kmp)
    alias(libs.plugins.conventions.linting)
    alias(libs.plugins.conventions.publishing)
    alias(libs.plugins.conventions.jvm.functional.test)
    alias(libs.plugins.kotlin.serialization)
}

kotlinConventions {
    internalChasmApi = false
}

val isCi = !System.getenv("GITHUB_ACTIONS").isNullOrEmpty()

val webSourceSetPrefixes = listOf("web", "js", "wasmJs")

val testsuiteRevision = "de056c60895ff589996da758c91200cda41feebe"
val testsuiteDirectory = layout.buildDirectory.dir("wasi-testsuite/$testsuiteRevision")
val testsuitePrograms = testsuiteDirectory.map { directory -> directory.dir("tests") }

val fetchWasiTestsuite = tasks.register<Exec>("fetchWasiTestsuite") {
    val directory = testsuiteDirectory.get().asFile
    val fetched = directory.resolve("tests")
    outputs.dir(directory)
    onlyIf { !fetched.exists() }
    commandLine(
        "sh",
        "-c",
        "git init -q '$directory' && cd '$directory' && " +
            "git config core.autocrlf false && " +
            "git config remote.origin.url https://github.com/WebAssembly/wasi-testsuite.git && " +
            "git sparse-checkout set --no-cone '/tests/*/testsuite/' '!wasm32-wasip3/' && " +
            "git fetch -q --depth 1 --filter=blob:none origin $testsuiteRevision && " +
            "git checkout -q FETCH_HEAD",
    )
}

kotlin {
    explicitApi()

    android {
        namespace = "io.github.charlietap.chasm.system1"
    }

    compilerOptions {
        freeCompilerArgs.add("-Xreturn-value-checker=full")
    }

    validatePublicAbi()

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("chasm") {
                group("jvmAndAndroid") {
                    withJvm()
                    withCompilations { compilation -> compilation.target.platformType == KotlinPlatformType.androidJvm }
                }
                group("native") {
                    group("posix") {
                        group("apple")
                        group("linux")
                    }
                }
            }
        }
    }

    js {
        nodejs {
            testTask {
                filter.excludeTestsMatching("*.Stored*")
            }
        }
        browser {
            testTask {
                filter.excludeTestsMatching("*.NoStorageTest.*")
                useKarma {
                    if (isCi) {
                        useFirefoxHeadless()
                    } else {
                        useChromeHeadless()
                    }
                }
            }
        }
        compilerOptions {
            target.set("es2020")
        }
    }

    wasmJs {
        nodejs {
            testTask {
                filter.excludeTestsMatching("*.Stored*")
            }
        }
        browser {
            testTask {
                filter.excludeTestsMatching("*.NoStorageTest.*")
                useKarma {
                    if (isCi) {
                        useFirefoxHeadless()
                    } else {
                        useChromeHeadless()
                    }
                }
            }
        }
    }

    targets.withType<KotlinNativeTarget>().configureEach {
        val definition = if (konanTarget.family == Family.MINGW) "windows" else "posix"
        compilations.named("main") {
            cinterops.create("host") {
                definitionFile.set(file("src/nativeInterop/cinterop/$definition.def"))
            }
        }
    }

    sourceSets {
        matching { sourceSet -> webSourceSetPrefixes.any { prefix -> sourceSet.name.startsWith(prefix) } }.configureEach {
            languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
        }

        commonMain {
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        named("chasmMain") {
            dependencies {
                api(projects.embeddingApi)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.kotlinx.serialization)
            }
        }

        named("chasmTest") {
            dependencies {
                implementation(projects.chasm)
                implementation(projects.test.fixture.typeSystem)
                implementation(libs.kotlinx.io.core)
            }
        }

        jvmTest {
            dependencies {
                implementation(projects.chasmClassCompiler)
                implementation(projects.runtimeCompiled)
            }
        }
    }
}

tasks.withType<KotlinNativeCompile>().configureEach {
    compilerOptions {
        optIn.add("kotlinx.cinterop.ExperimentalForeignApi")
    }
}

tasks.withType<Test>().configureEach {
    dependsOn(fetchWasiTestsuite)
    inputs.dir(testsuitePrograms).withPathSensitivity(PathSensitivity.RELATIVE)
    environment("WASI_TESTSUITE", testsuiteDirectory.get().asFile.absolutePath)
}

tasks.withType<KotlinNativeTest>().configureEach {
    dependsOn(fetchWasiTestsuite)
    inputs.dir(testsuitePrograms).withPathSensitivity(PathSensitivity.RELATIVE)
    environment("WASI_TESTSUITE", testsuiteDirectory.get().asFile.absolutePath)
    environment("SIMCTL_CHILD_WASI_TESTSUITE", testsuiteDirectory.get().asFile.absolutePath)
}

tasks.withType<KotlinJsTest>().configureEach {
    nodeJsArgs.add("--experimental-wasm-jspi")
    dependsOn(fetchWasiTestsuite)
    inputs.dir(testsuitePrograms).withPathSensitivity(PathSensitivity.RELATIVE)
    environment("WASI_TESTSUITE", testsuiteDirectory.get().asFile.absolutePath)
}

configure<PublishingConventionsExtension> {
    name = "system1"
    description = "WASI Preview 1 for Chasm: files, clocks, arguments, environment, random and standard streams"
}

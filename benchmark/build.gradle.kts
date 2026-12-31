import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jmailen.gradle.kotlinter.tasks.ConfigurableKtLintTask

plugins {
    alias(libs.plugins.kotlin.allopen)
    alias(libs.plugins.kotlin.benchmark)

    alias(libs.plugins.conventions.kmp)
    alias(libs.plugins.conventions.linting)
    alias(libs.plugins.kotlinx.test.resources)
}

val isMacOsArm64Host =
    System.getProperty("os.name") == "Mac OS X" &&
        System.getProperty("os.arch") in setOf("aarch64", "arm64")

allOpen {
    annotation("org.openjdk.jmh.annotations.State")
    annotation("kotlinx.benchmark.State")
}

benchmark {
    configurations {
        register("runtimeType") {
            include(".*RuntimeTypeBenchmark.*")
        }
        register("cast") {
            include(".*CastBenchmark.*")
        }
        register("functionCall") {
            include(".*FunctionCallBenchmark.*")
        }
        register("hostFunction") {
            include(".*HostFunctionBenchmark.*")
        }
        register("wasmFunction") {
            include(".*HostFunctionBenchmark.wasm.*")
        }
        register("hostException") {
            include(".*HostExceptionBenchmark.*")
        }
        register("managedHeapRetainedRootCollection") {
            include(".*ManagedHeapRetainedRootCollectionBenchmark.*")
        }
        register("gc") {
            include(".*GcBenchmark.*")
        }
        register("linearMemory") {
            include(".*LinearMemory(Benchmark|BulkBenchmark|LifecycleBenchmark|DeferredPageBenchmark).*")
        }
    }

    targets {
        register("jvm")
        if (isMacOsArm64Host) {
            register("macosArm64")
        }
    }
}

kotlin {
    android {
        namespace = "io.github.charlietap.chasm.benchmark"
    }

    jvm()
    macosArm64()

    sourceSets {
        androidMain {
            dependencies {
                implementation(libs.jmh.core)
            }
        }

        commonMain {
            dependencies {
                implementation(projects.chasm)
                implementation(projects.executor.callCore)
                implementation(projects.executor.dispatch)
                implementation(projects.executor.interpreter)
                implementation(projects.libs.benchmark)
                implementation(projects.libs.stack)
                implementation(projects.memory)
                implementation(projects.test.fixture.runtime)

                implementation(libs.kotlinx.benchmark)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.test.resources)
            }
        }

        jvmMain {
            dependencies {
                implementation(projects.runtimeCompiled)
                implementation(projects.chasmClassCompiler)
            }
        }
    }
}

tasks.register<JavaExec>("coremark") {
    group = "benchmark"
    description = "Run the Coremark benchmark"
    classpath = kotlin.jvm().compilations["main"].run { runtimeDependencyFiles + output.allOutputs }
    mainClass.set("io.github.charlietap.chasm.benchmark.coremark.CoremarkBenchmarkKt")
}

tasks.register<JavaExec>("coremarkCompiled") {
    group = "benchmark"
    description = "Run the Coremark benchmark compiled ahead of time to JVM classes"
    classpath = kotlin.jvm().compilations["main"].run { runtimeDependencyFiles + output.allOutputs }
    mainClass.set("io.github.charlietap.chasm.benchmark.coremark.CompiledCoremarkBenchmarkKt")
    jvmArgs("-Xss32m")
}

tasks.withType<JavaExec>().configureEach {
    if (JavaVersion.current() >= JavaVersion.VERSION_24) {
        jvmArgs("--enable-native-access=ALL-UNNAMED")
    }
    providers.gradleProperty("benchmark.jvmArgs").orNull?.let { options -> jvmArgs(options.split(' ').filter(String::isNotBlank)) }
}

tasks.withType<ConfigurableKtLintTask>().configureEach {
    mustRunAfter(tasks.named { taskName -> taskName.endsWith("BenchmarkGenerate") })
}

tasks.withType<KotlinNativeCompile>().configureEach {
    if (name.contains("Benchmark")) {
        // kotlinx-benchmark copies the main compilation arguments after creating this task.
        // Drop the convention-provided copy so each argument is supplied once.
        compilerOptions.freeCompilerArgs.set(emptyList())
    }
}

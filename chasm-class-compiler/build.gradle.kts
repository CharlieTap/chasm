plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.build.config)

    alias(libs.plugins.conventions.kotlin)
    alias(libs.plugins.conventions.linting)
    alias(libs.plugins.conventions.publishing)
    alias(libs.plugins.conventions.jvm.functional.test)
}

configure<PublishingConventionsExtension> {
    name = "chasm-class-compiler"
    description = "Compiles wasm modules to JVM classes"
}

kotlinConventions {
    jvmBytecodeVersion.set(libs.versions.java.plugin.bytecode.version.map(String::toInt))
}

buildConfig {
    packageName("io.github.charlietap.chasm.jvm")
    buildConfigField("VERSION", version.toString())
}

kotlin {
    jvm()

    compilerOptions {
        freeCompilerArgs.add("-Xreturn-value-checker=full")
    }

    validatePublicAbi()

    sourceSets {
        commonMain {
            dependencies {
                api(projects.config)
                api(projects.embeddingApi)

                implementation(projects.ast)
                implementation(projects.moduleDeclarations)
                implementation(projects.compiler.driver)
                implementation(projects.compiler.frontend)
                implementation(projects.compiler.backendClass)
                implementation(projects.module)
                implementation(projects.runtime.compiledFormat)
                implementation(projects.validator)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.result)
            }
        }
        commonTest {
            dependencies {
                implementation(projects.chasm)
                implementation(projects.libs.parallelCoroutines)
                implementation(projects.runtimeCompiled)
                implementation(libs.asm)
                implementation(libs.asm.tree)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
    }
}

tasks.register("test") {
    group = "verification"
    description = "Run JVM tests for the fast development loop"
    dependsOn(tasks.named("jvmTest"))
}

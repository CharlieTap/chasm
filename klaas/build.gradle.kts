import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    alias(libs.plugins.conventions.kmp.jvm)
    alias(libs.plugins.conventions.linting)
    alias(libs.plugins.conventions.publishing)
    alias(libs.plugins.conventions.jvm.functional.test)
    alias(libs.plugins.burst)
}

kotlin {
    explicitApi()

    android {
        namespace = "io.github.charlietap.klaas"
        withHostTest {}
    }

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    sourceSets {
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.asm)
                implementation(libs.asm.tree)
                implementation(libs.asm.util)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    jvmArgs("-Xverify:all")
}

configure<PublishingConventionsExtension> {
    name = "klaas"
    description = "Writes JVM class files from Kotlin"
}

tasks.register("printBenchClasspath") {
    val classpath = kotlin.jvm().compilations.getByName("test").let { compilation -> compilation.output.allOutputs + compilation.runtimeDependencyFiles }
    dependsOn("jvmTestClasses")
    doLast {
        println("BENCH_CLASSPATH=" + classpath.asPath)
    }
}

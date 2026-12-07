plugins {
    alias(libs.plugins.conventions.kmp.jvm)
    alias(libs.plugins.conventions.linting)
    alias(libs.plugins.conventions.publishing)
}

kotlin {
    android {
        namespace = "io.github.charlietap.chasm.compiler.backend.dex"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.ast)
                api(projects.cir)
                api(projects.compiler.backendAnalysis)
                api(projects.config)
                api(projects.dexter)
                api(projects.moduleDeclarations)
                api(projects.libs.parallel)

                implementation(projects.runtime.compiledFormat)
            }
        }

        jvmTest {
            dependencies {
                implementation(projects.compiler.driver)
                implementation(projects.compiler.frontend)
                implementation(projects.decoder)
                implementation(projects.embeddingApi)
                implementation(projects.module)
                implementation(projects.validator)
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.result)
                implementation(libs.smali.baksmali)

                runtimeOnly(projects.runtimeCompiled)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    providers.systemPropertiesPrefixedBy("codegen.").get().forEach { (key, value) -> systemProperty(key, value) }
}

configure<PublishingConventionsExtension> {
    name = "compiler-backend-dex"
    description = "Lowers Chasm IR to DEX bytecode for Android"
}

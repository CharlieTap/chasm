package io.github.charlietap.corpus.plugin

import io.github.charlietap.corpus.lib.CorpusPhase
import io.github.charlietap.corpus.lib.DexInputKind
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.ProjectLayout
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import javax.inject.Inject

open class WasmCorpusPluginExtension
    @Inject
    constructor(
        layout: ProjectLayout,
        objects: ObjectFactory,
    ) {
        val corpusRepositoryUrl: Property<String> = objects.property(String::class.java)
            .convention("https://github.com/CharlieTap/wasm-corpus.git")

        val corpusRef: Property<String> = objects.property(String::class.java).convention("main")

        val corpusRunner: Property<String> = objects.property(String::class.java)

        val testPackageName: Property<String> = objects.property(String::class.java)

        val phase: Property<CorpusPhase> = objects.property(CorpusPhase::class.java).convention(CorpusPhase.INVOCATION)

        val engines: SetProperty<String> = objects.setProperty(String::class.java).convention(listOf("interpreter", "compiled"))

        val warmups: Property<Int> = objects.property(Int::class.javaObjectType).convention(0)

        val rounds: Property<Int> = objects.property(Int::class.javaObjectType).convention(0)

        val dexInput: Property<DexInputKind> = objects.property(DexInputKind::class.java).convention(DexInputKind.JAR)

        val baselineWarmups: Property<Int> = objects.property(Int::class.javaObjectType).convention(1)

        val baselineRounds: Property<Int> = objects.property(Int::class.javaObjectType).convention(3)

        val versions: ListProperty<String> = objects.listProperty(String::class.java).convention(listOf("1.0"))

        val languages: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

        val requiredFeatures: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

        val excludedFeatures: ListProperty<String> = objects.listProperty(String::class.java)
            .convention(listOf("memory64", "simd", "relaxed-simd"))

        val tags: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

        val excludedTags: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

        val size: Property<String> = objects.property(String::class.java)

        val duration: Property<String> = objects.property(String::class.java)

        val targets: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

        val excludedTargets: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

        val noisyTargets: ListProperty<String> = objects.listProperty(String::class.java).convention(emptyList())

        val deviceKeepRules: ConfigurableFileCollection = objects.fileCollection()

        val fixedDexCompilerClasspath: ConfigurableFileCollection = objects.fileCollection()

        val fixedDexCompilerMainClass: Property<String> = objects.property(String::class.java)

        val corpusDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.buildDirectory.dir(DIR_CORPUS),
        )

        val corpusFixtureDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.buildDirectory.dir(DIR_CORPUS_FIXTURES),
        )

        val corpusTestsDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.buildDirectory.dir(DIR_CORPUS_TESTS),
        )

        val corpusResourcesDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.buildDirectory.dir(DIR_CORPUS_RESOURCES),
        )

        val corpusFixedDexDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.buildDirectory.dir(DIR_CORPUS_FIXED_DEX),
        )

        val corpusMeasurementsDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.buildDirectory.dir(DIR_CORPUS_MEASUREMENTS),
        )

        val corpusReportsDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.buildDirectory.dir(DIR_CORPUS_REPORTS),
        )

        val corpusBaselineDirectory: DirectoryProperty = objects.directoryProperty().convention(
            layout.settingsDirectory.dir(DIR_CORPUS_BASELINE),
        )

        private companion object {
            const val DIR_CORPUS = "wasm-corpus"
            const val DIR_CORPUS_FIXTURES = "wasm-corpus-fixtures"
            const val DIR_CORPUS_TESTS = "wasm-corpus-tests"
            const val DIR_CORPUS_RESOURCES = "wasm-corpus-resources"
            const val DIR_CORPUS_FIXED_DEX = "wasm-corpus-fixed-dex"
            const val DIR_CORPUS_MEASUREMENTS = "corpus/measurements"
            const val DIR_CORPUS_REPORTS = "reports/corpus"
            const val DIR_CORPUS_BASELINE = "baselines/corpus"
        }
    }

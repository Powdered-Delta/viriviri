import javax.inject.Inject
import org.gradle.process.ExecOperations

plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.jetbrains.kotlin.android)
}

abstract class GenerateDomainDictionary @Inject constructor(
    private val exec: ExecOperations,
) : DefaultTask() {
  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val wordLists: DirectoryProperty

  @get:InputFile
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val generator: RegularFileProperty

  @get:OutputDirectory abstract val assets: DirectoryProperty
  @get:OutputFile abstract val review: RegularFileProperty

  @TaskAction
  fun generate() {
    exec.exec {
      commandLine("uv", "run", "--no-project", "--script", generator.get().asFile,
          wordLists.get().asFile, assets.get().asFile, review.get().asFile)
    }
  }
}

androidComponents.onVariants { variant ->
  val generate = tasks.register<GenerateDomainDictionary>(
      "generate${variant.name.replaceFirstChar { it.uppercase() }}DomainDictionary") {
    wordLists.set(layout.projectDirectory.dir("lexicons"))
    generator.set(layout.projectDirectory.file("tools/build_domain_dictionary.py"))
    review.set(layout.buildDirectory.file("reports/domain-dictionary/${variant.name}/review.tsv"))
  }
  variant.sources.assets?.addGeneratedSourceDirectory(generate, GenerateDomainDictionary::assets)
}
android {
  namespace = "com.m0e_n00b.inputmethod.engine"
  compileSdk = 36
  defaultConfig {
    minSdk = 34
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  kotlinOptions { jvmTarget = "17" }
}
dependencies {
  api(project(":spatial-workbench-core"))
  implementation("org.wolvic.thirdparty:openwnn:1.3.7")
  testImplementation(libs.junit)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.espresso.core)
}

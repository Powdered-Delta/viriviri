/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import org.gradle.api.tasks.Exec
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.jetbrains.kotlin.android)
  alias(libs.plugins.meta.spatial.plugin)
  alias(libs.plugins.jetbrains.kotlin.plugin.compose)
}

// Keep the keyboard's per-hit draw offset in the SDK cursor renderer.
abstract class SpatialCursorOffsetVisitor : AsmClassVisitorFactory<InstrumentationParameters.None> {
  override fun isInstrumentable(classData: ClassData) =
      classData.className == "com.meta.spatial.isdk.IsdkDefaultCursorSystem"

  override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
      object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
        private var patchedReads = 0

        override fun visitMethod(access: Int, name: String, descriptor: String,
            signature: String?, exceptions: Array<out String>?): MethodVisitor {
          val downstream = super.visitMethod(access, name, descriptor, signature, exceptions)
          if (name != "execute" || descriptor != "()V") return downstream
          return object : MethodVisitor(Opcodes.ASM9, downstream) {
            private var lastRefLoad = -1
            private var hitLocal = -1

            override fun visitVarInsn(opcode: Int, index: Int) {
              if (opcode == Opcodes.ALOAD) lastRefLoad = index
              super.visitVarInsn(opcode, index)
            }

            override fun visitMethodInsn(opcode: Int, owner: String, name: String,
                descriptor: String, isInterface: Boolean) {
              if (owner == "com/meta/spatial/runtime/HitInfo" && name == "getNormal" &&
                  descriptor == "()Lcom/meta/spatial/core/Vector3;") hitLocal = lastRefLoad
              super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
            }

            override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) {
              super.visitFieldInsn(opcode, owner, name, descriptor)
              if (opcode != Opcodes.GETFIELD || owner != "com/meta/spatial/isdk/IsdkDefaultCursorSystem" ||
                  name != "cursorConfigZOffset" || descriptor != "F") return
              check(hitLocal >= 0) { "Spatial SDK cursor offset read has no HitInfo" }
              super.visitVarInsn(Opcodes.ALOAD, hitLocal)
              super.visitMethodInsn(Opcodes.INVOKESTATIC, "com/m0e_n00b/viriviri/SpatialCursorOffset",
                  "forHit", "(FLcom/meta/spatial/runtime/HitInfo;)F", false)
              hitLocal = -1
              patchedReads++
            }

            override fun visitMaxs(maxStack: Int, maxLocals: Int) {
              super.visitMaxs(maxStack + 1, maxLocals)
            }
          }
        }

        override fun visitEnd() {
          check(patchedReads == 2) { "Expected two Spatial SDK cursor offset reads, found $patchedReads" }
          super.visitEnd()
        }
      }
}

// Adapt only the per-source click mask. The SDK keeps its input state, target locking and MotionEvents.
abstract class CockpitPanelInputVisitor : AsmClassVisitorFactory<InstrumentationParameters.None> {
  override fun isInstrumentable(classData: ClassData) =
      classData.className == "com.meta.spatial.runtime.PanelInputListener"

  override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
      object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
        private var patchedReads = 0

        override fun visitMethod(access: Int, name: String, descriptor: String,
            signature: String?, exceptions: Array<out String>?): MethodVisitor {
          val downstream = super.visitMethod(access, name, descriptor, signature, exceptions)
          if (name != "onInput" || descriptor !=
              "(Lcom/meta/spatial/runtime/SceneObject;Lcom/meta/spatial/runtime/HitInfo;Lcom/meta/spatial/core/Entity;IIJ)Z") return downstream
          return object : MethodVisitor(Opcodes.ASM9, downstream) {
            override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) {
              super.visitFieldInsn(opcode, owner, name, descriptor)
              if (opcode != Opcodes.GETFIELD || owner != "com/meta/spatial/runtime/PanelInputListener" ||
                  name != "clickButtons" || descriptor != "I") return
              super.visitVarInsn(Opcodes.ALOAD, 3)
              super.visitMethodInsn(Opcodes.INVOKESTATIC,
                  "com/m0e_n00b/viriviri/AnalogWorkbenchSummonSystemKt", "immersivePanelClickButtons",
                  "(ILcom/meta/spatial/core/Entity;)I", false)
              patchedReads++
            }
          }
        }

        override fun visitEnd() {
          check(patchedReads == 2) { "Expected two Spatial SDK panel click-mask reads, found $patchedReads" }
          super.visitEnd()
        }
      }
}

check(libs.versions.spatialsdk.get() == "0.13.2") {
  "Review the spatial cursor and cockpit button instrumentation when upgrading Meta Spatial SDK."
}
androidComponents.onVariants { variant ->
  variant.instrumentation.transformClassesWith(
      SpatialCursorOffsetVisitor::class.java, InstrumentationScope.ALL) {}
  variant.instrumentation.transformClassesWith(
      CockpitPanelInputVisitor::class.java, InstrumentationScope.ALL) {}
}

/*
 * Keep the installed debug APK identifiable from inside the headset. Git is
 * optional in packaged/source archives, so fall back without failing Gradle.
 */
val gitSha =
    runCatching {
      providers.exec {
        workingDir = rootProject.projectDir
        commandLine("git", "rev-parse", "--short=8", "HEAD")
      }.standardOutput.asText.get().trim()
    }.getOrDefault("").ifBlank { "nogit" }

android {
  namespace = "com.m0e_n00b.viriviri"
  //noinspection GradleDependency
  compileSdk = 36

  defaultConfig {
    applicationId = "com.m0e_n00b.viriviri"
    minSdk = 34
    // HorizonOS is Android 14 (API level 34)
    //noinspection OldTargetApi,ExpiredTargetSdkVersion
    targetSdk = 34
    versionCode = 1
    versionName = "0.1.0"

    buildConfigField("String", "GIT_SHA", "\"$gitSha\"")

    // Input injection (the synthetic panel-click driver used for automated debugging) is OPT-IN at
    // BUILD time, not at runtime.
    //
    // Rationale: a build handed to a human for manual verification must never be able to take input
    // over. The driver dispatches events with a controller entity as their source, and
    // PanelInputListener keeps exactly one hover owner per panel — so an injection session can leave a
    // panel bound to the injector and make the real controller look dead until the app restarts.
    // Gating at build time means the manual-verification APK contains no reachable path at all:
    //   default                        -> INPUT_INJECTION_ENABLED = false  (safe for hand testing)
    //   -Pviriviri.inputInjection=true -> true                             (automation only, never ship)
    val inputInjectionEnabled =
        (project.findProperty("viriviri.inputInjection") as String?)?.toBooleanStrictOrNull() ?: false
    buildConfigField("boolean", "INPUT_INJECTION_ENABLED", inputInjectionEnabled.toString())

    val themeAuditEnabled = providers.gradleProperty("viriviri.themeAudit").orNull == "true"
    buildConfigField("boolean", "THEME_AUDIT_ENABLED", themeAuditEnabled.toString())

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Update the ndkVersion to the right version for your app
    // ndkVersion = "27.0.12077973"
  }

  packaging { resources.excludes.add("META-INF/LICENSE") }

  lint {
    abortOnError = false
    checkReleaseBuilds = false
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  buildFeatures {
    buildConfig = true
    compose = true
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  kotlinOptions { jvmTarget = "17" }
}

//noinspection UseTomlInstead
dependencies {
  implementation(project(":spatial-workbench-compose"))
  implementation(project(":input-method-engine"))
  implementation(project(":playback-stage-core"))
  implementation(libs.androidx.core.ktx)
  testImplementation(libs.junit)
  testImplementation("org.json:json:20240303")
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.espresso.core)

  // Meta Spatial SDK libs
  implementation(libs.meta.spatial.sdk.base)
  implementation(libs.meta.spatial.sdk.compose)
  implementation(libs.meta.spatial.sdk.ovrmetrics)
  implementation(libs.meta.spatial.sdk.toolkit)
  implementation(libs.meta.spatial.sdk.vr)
  implementation(libs.meta.spatial.sdk.isdk)
  implementation(libs.meta.spatial.sdk.castinputforward)
  implementation(libs.meta.spatial.sdk.hotreload)
  implementation(libs.meta.spatial.sdk.datamodelinspector)

  // Compose Dependencies
  implementation("androidx.appcompat:appcompat:1.7.0")
  implementation("com.linecorp:apng:1.12.0")
  implementation("androidx.compose.material:material")
  implementation("androidx.compose.material:material-icons-extended")
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.ui.test.junit4)
  debugImplementation(libs.androidx.ui.tooling)
  debugImplementation(libs.androidx.ui.test.manifest)

  implementation("androidx.media3:media3-exoplayer:1.4.1")
  implementation("androidx.media3:media3-exoplayer-dash:1.4.1")
  implementation("androidx.media3:media3-ui:1.4.1")
  implementation("androidx.navigation:navigation-compose:2.8.2")
}

val projectDir = layout.projectDirectory
val sceneDirectory = projectDir.dir("scenes")

spatial {
  allowUsageDataCollection.set(true)
  scenes {
    // Keep the scene exporter explicit so Windows builds include authored GLXF assets.
    cliPath.set("D:\\Program Files\\Meta Spatial Editor\\v16\\Resources\\CLI.exe")

    exportItems {
      item {
        projectPath.set(sceneDirectory.file("Main.metaspatial"))
        outputPath.set(projectDir.dir("src/main/assets/scenes"))
      }
    }
    hotReload {
      appPackage.set("com.m0e_n00b.viriviri")
      appMainActivity.set(".SpatialVideoSampleActivity")
      assetsDir.set(File("src/main/assets"))
    }
  }
}

// The immersive default environment is an exported GLXF asset, not an optional build byproduct.
tasks.named("preBuild") {
  dependsOn("export")
}

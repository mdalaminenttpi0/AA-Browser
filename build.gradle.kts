import java.util.Base64
import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

abstract class DecodeDebugKeystoreTask : DefaultTask() {
  @get:Internal abstract val base64File: RegularFileProperty

  @get:Internal abstract val keystoreFile: RegularFileProperty

  @TaskAction
  fun decode() {
    val outFile = keystoreFile.get().asFile
    if (outFile.exists()) return
    val inFile = base64File.get().asFile
    if (!inFile.exists()) return
    val cleaned = inFile.readText().replace(Regex("\\s+"), "")
    if (cleaned.isNotEmpty()) {
      outFile.writeBytes(Base64.getDecoder().decode(cleaned))
    }
  }
}

val decodeDebugKeystore =
  tasks.register<DecodeDebugKeystoreTask>("decodeDebugKeystore") {
    base64File.set(layout.projectDirectory.file("debug.keystore.base64"))
    keystoreFile.set(layout.projectDirectory.file("debug.keystore"))
  }

subprojects {
  tasks
    .matching {
      it.name == "validateSigningDebug" ||
        it.name == "validateSigningDebugAndroidTest" ||
        it.name == "preDebugBuild"
    }
    .configureEach { dependsOn(decodeDebugKeystore) }
}

import com.android.build.gradle.LibraryExtension
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

fun KotlinMultiplatformExtension.configureEndoscope(tvos: Boolean = false) {
    val toolchains = project.extensions.getByType(JavaToolchainService::class.java)
    project.tasks.withType(Test::class.java).configureEach {
        javaLauncher.set(toolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    }
    configureKmmTargets(js = false, tvos = tvos, watchos = false, macosx = false)
    sourceSets.getByName("commonMain").dependencies {
        api("com.mirego.endoscope:endoscope-core:${Versions.ENDOSCOPE}")
        implementation("com.mirego.endoscope:endoscope-schema:${Versions.ENDOSCOPE}")
    }
    sourceSets.getByName("commonTest").dependencies {
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${Versions.KOTLINX_COROUTINES}")
        implementation("org.jetbrains.kotlin:kotlin-test-common")
        implementation("org.jetbrains.kotlin:kotlin-test-annotations-common")
    }
    for (name in listOf("jvmTest", "androidUnitTest")) {
        sourceSets.getByName(name).dependencies {
            implementation("org.jetbrains.kotlin:kotlin-test")
            implementation("org.jetbrains.kotlin:kotlin-test-junit")
        }
    }
}

fun KotlinMultiplatformExtension.configureVmdEndoscope() {
    configureEndoscope()
    for (name in listOf("commonMain", "commonTest", "androidUnitTest")) {
        sourceSets.getByName(name).kotlin.srcDir("../vmd-shared/src/$name/kotlin")
    }
    for (name in listOf("jvmTest", "iosTest")) {
        sourceSets.getByName(name).kotlin.srcDir("../vmd-shared/src/hostTest/kotlin")
    }
    sourceSets.getByName("androidUnitTest").dependencies {
        implementation("org.robolectric:robolectric:${Versions.ROBOLECTRIC}")
    }
}

fun LibraryExtension.configureEndoscopeAndroid(module: String) {
    namespace = "com.mirego.trikot.endoscope.$module"
    compileSdk = Versions.Android.ENDOSCOPE_COMPILE_SDK
    defaultConfig.minSdk = Versions.Android.MIN_SDK
    buildFeatures.buildConfig = false
    compileOptions {
        sourceCompatibility(Versions.JVM_TOOLCHAIN)
        targetCompatibility(Versions.JVM_TOOLCHAIN)
    }
}

plugins {
    id("com.android.library")
    kotlin("multiplatform")
    id("mirego.publish")
}

group = "com.mirego.trikot"

kotlin {
    configureKmmTargets(js = false, tvos = false, watchos = false, macosx = false)

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(Project.TRIKOT_VIEWMODELS_DECLARATIVE))
                implementation(project(Project.TRIKOT_STREAMS))
                api("com.mirego.endoscope:endoscope-core:${Versions.ENDOSCOPE}")
                implementation("com.mirego.endoscope:endoscope-schema:${Versions.ENDOSCOPE}")
            }
        }

        val jvmAndAndroidMain by creating {
            dependsOn(commonMain)
        }

        val jvmMain by getting {
            dependsOn(jvmAndAndroidMain)
        }

        val androidMain by getting {
            dependsOn(jvmAndAndroidMain)
        }

        val commonTest by getting {
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${Versions.KOTLINX_COROUTINES}")
                implementation("org.jetbrains.kotlin:kotlin-test-common")
                implementation("org.jetbrains.kotlin:kotlin-test-annotations-common")
            }
        }

        val jvmTest by getting {
            dependencies {
                implementation("org.jetbrains.kotlin:kotlin-test")
                implementation("org.jetbrains.kotlin:kotlin-test-junit")
            }
        }

        val androidUnitTest by getting {
            dependencies {
                implementation("org.jetbrains.kotlin:kotlin-test")
                implementation("org.jetbrains.kotlin:kotlin-test-junit")
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    if (name.endsWith("UnitTest")) enabled = false
}

android {
    namespace = "com.mirego.trikot.endoscope.vmdstreams"
    defaultConfig {
        compileSdk = Versions.Android.ENDOSCOPE_COMPILE_SDK
        minSdk = Versions.Android.MIN_SDK
    }

    buildFeatures {
        buildConfig = false
    }
    compileOptions {
        sourceCompatibility(JavaVersion.VERSION_17)
        targetCompatibility(JavaVersion.VERSION_17)
    }
}

plugins {
    id("com.android.library")
    kotlin("multiplatform")
    id("mirego.publish")
}

group = "com.mirego.trikot"

kotlin {
    configureEndoscope(tvos = true)
    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(Project.TRIKOT_VIEWMODELS))
                implementation(project(Project.TRIKOT_STREAMS))
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(project(":trikot-streams:coroutines-interop"))
            }
        }
    }
}

android {
    configureEndoscopeAndroid("viewmodels")
}

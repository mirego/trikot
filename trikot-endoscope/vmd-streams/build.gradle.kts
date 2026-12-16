plugins {
    id("com.android.library")
    kotlin("multiplatform")
    id("mirego.publish")
}

group = "com.mirego.trikot"

kotlin {
    configureVmdEndoscope()
    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(Project.TRIKOT_VIEWMODELS_DECLARATIVE))
                implementation(project(Project.TRIKOT_STREAMS))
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
    }
}

android {
    configureEndoscopeAndroid("vmdstreams")
}

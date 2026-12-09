pluginManagement {
    resolutionStrategy {
        repositories {
            mavenLocal()
            maven("https://plugins.gradle.org/m2/")
            maven("https://s3.amazonaws.com/mirego-maven/public")
            maven("https://jitpack.io")
        }

        eachPlugin {
            if (requested.id.namespace == "kotlin-multiplatform") {
                useModule("org.jetbrains.kotlin:${requested.id.id}:${requested.version}")
            }
            if (requested.id.namespace == "mirego") {
                useModule("mirego:${requested.id.name}-plugin:${requested.version}")
            }
        }
    }
}
rootProject.name = "trikot"

val samplesEnabled = !extra.has("disable_samples")

include(":trikot-foundation:trikotFoundation")
include(":trikot-foundation:test-utils")
include(":trikot-streams:streams")
include(":trikot-streams:test-utils")
include(":trikot-streams:coroutines-interop")
include(":trikot-datasources:datasources-core")
include(":trikot-datasources:datasources-streams")
include(":trikot-datasources:datasources-flow")
include(":trikot-datasources:datasources-flow-filesystem")
include(":trikot-http:http")
include(":trikot-analytics:analytics")
include(":trikot-analytics:analytics-viewmodel")
include(":trikot-analytics:firebase-ktx")
include(":trikot-analytics:mixpanel-ktx")
include(":trikot-kword:kword")
include(":trikot-kword:kword-flow")
include(":trikot-kword:kword-streams")
include(":trikot-kword:kword-plugin")
include(":trikot-kword:kword-remote-update")
include(":trikot-viewmodels:viewmodels")
include(":trikot-viewmodels:databinding")
include(":trikot-viewmodels-declarative:viewmodels-declarative")
include(":trikot-viewmodels-declarative:compose")
include(":trikot-viewmodels-declarative-flow:viewmodels-declarative-flow")
include(":trikot-viewmodels-declarative-flow:compose-flow")
include(":trikot-viewmodels-declarative-flow:compose-tv-flow")
include(":trikot-viewmodels-declarative-annotations:viewmodels-annotations")
include(":trikot-viewmodels-declarative-compiler:viewmodels-declarative-compiler-core")
include(":trikot-viewmodels-declarative-compiler:viewmodels-declarative-compiler-streams")
include(":trikot-viewmodels-declarative-compiler:viewmodels-declarative-compiler-flow")
include(":trikot-bluetooth:bluetooth")
include(":trikot-graphql:graphql")
include(":trikot-endoscope:endoscope-vmd-flow")
include(":trikot-endoscope:endoscope-vmd-streams")
include(":trikot-endoscope:endoscope-viewmodels")
project(":trikot-endoscope:endoscope-viewmodels").projectDir = file("trikot-endoscope/viewmodels")
project(":trikot-endoscope:endoscope-vmd-streams").projectDir = file("trikot-endoscope/vmd-streams")
project(":trikot-endoscope:endoscope-vmd-flow").projectDir = file("trikot-endoscope/vmd-flow")
include(":trikot-swift-extensions-plugin")

if (samplesEnabled) {
    include(":trikot-kword:sample:common")
    include(":trikot-kword:sample:android")
    include(":trikot-viewmodels:sample:common")
    include(":trikot-viewmodels:sample:android")
    include(":trikot-viewmodels-declarative:sample:common")
    include(":trikot-viewmodels-declarative:sample:android")
    include(":trikot-viewmodels-declarative-flow:sample:common")
    include(":trikot-viewmodels-declarative-flow:sample:android")
}

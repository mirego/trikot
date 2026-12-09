package com.mirego.trikot.swiftextensions

import org.gradle.api.Plugin
import org.gradle.api.Project

class TrikotSwiftExtensionsPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension: TrikotSwiftExtensionsExtension = project.extensions.create(
            "trikotSwiftExtensions",
            TrikotSwiftExtensionsExtension::class.java
        )

        project.tasks.register("syncTrikotSwiftExtensions", SyncSwiftExtensionsTask::class.java) { task ->
            task.frameworkName.set(extension.frameworkName)
            task.modules.set(extension.modules)
            task.outputDir.set(extension.outputDir)
        }
    }
}

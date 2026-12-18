import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.tasks.TaskAction

abstract class TagVersionTask : DefaultTask() {
    @TaskAction
    fun tagVersion() {
        try {
            val version = project.property("version").toString()
            if (ReleaseChannel.isExperimental(project.rootDir)) {
                annotatedTag(version, ReleaseChannel.EXPERIMENTAL_TAG_MESSAGE, project.rootDir)
            } else {
                "git tag $version".runCommand(workingDir = project.rootDir)
            }
            "git push origin --tags".runCommand(workingDir = project.rootDir)
        } catch (e: Exception) {
            println("Unable to tag: ${e.message}")
        }
    }

    private fun annotatedTag(version: String, message: String, workingDir: File) {
        val exitCode = ProcessBuilder("git", "tag", "-a", version, "-m", message)
            .directory(workingDir)
            .start()
            .waitFor()
        check(exitCode == 0) { "git tag exited with $exitCode" }
    }
}

import java.io.File

object ReleaseChannel {
    const val EXPERIMENTAL_QUALIFIER = "endoscope"
    const val EXPERIMENTAL_TAG_MESSAGE = "Experimental build from a feature branch: requires Kotlin 2.4+, not for general use"

    fun isExperimental(rootDir: File): Boolean {
        val branch = System.getenv("GITHUB_REF_NAME") ?: "git rev-parse --abbrev-ref HEAD".runCommand(workingDir = rootDir)
        return branch != "master"
    }
}

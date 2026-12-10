import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Turns the `.agsl` files in the repository's `shaders/` folder into a Kotlin object, so the
 * library tests, the sample apps and the benchmarks all use the same shader sources as the
 * Rust tests.
 *
 * `caustics.agsl` becomes `SampleShaders.caustics`, and `SampleShaders.all` maps every file
 * name (without extension) to its source.
 */
@CacheableTask
abstract class GenerateShaderSources : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val shaders: ConfigurableFileCollection

    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val visibility: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val files = shaders.files.filter { it.extension == "agsl" }.sortedBy { it.name }
        val vis = visibility.get()
        val code = buildString {
            appendLine("// Generated from shaders/*.agsl by GenerateShaderSources. Do not edit.")
            appendLine("package ${packageName.get()}")
            appendLine()
            appendLine("$vis object SampleShaders {")
            for (file in files) {
                val name = file.nameWithoutExtension.toCamelCase()
                val text = file.readText().replace("$", "\${'$'}")
                require("\"\"\"" !in text) { "${file.name} contains a triple quote" }
                appendLine("    $vis val $name: String = \"\"\"")
                appendLine(text.trimEnd())
                appendLine("\"\"\"")
                appendLine()
            }
            appendLine("    /** Every sample shader by name. */")
            appendLine("    $vis val all: Map<String, String> = mapOf(")
            for (file in files) {
                appendLine("        \"${file.nameWithoutExtension}\" to ${file.nameWithoutExtension.toCamelCase()},")
            }
            appendLine("    )")
            appendLine("}")
        }
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        val out = dir.resolve(packageName.get().replace('.', '/')).resolve("SampleShaders.kt")
        out.parentFile.mkdirs()
        out.writeText(code)
    }

    private fun String.toCamelCase(): String =
        split('-', '_', ' ').filter { it.isNotEmpty() }.mapIndexed { i, part ->
            if (i == 0) part.replaceFirstChar { it.lowercase() } else part.replaceFirstChar { it.uppercase() }
        }.joinToString("")
}

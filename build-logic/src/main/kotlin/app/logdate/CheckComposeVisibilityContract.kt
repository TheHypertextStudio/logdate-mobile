package app.logdate

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor
import javax.inject.Inject

/** Fails when Compose UI shows, hides, or swaps through a bare branch. See [ComposeVisibilityContract]. */
@CacheableTask
abstract class CheckComposeVisibilityContract
    @Inject
    constructor(
        private val workers: WorkerExecutor,
    ) : DefaultTask() {
        @get:Classpath abstract val parserClasspath: ConfigurableFileCollection

        @get:InputFiles
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val sources: ConfigurableFileCollection

        @get:InputFile
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val budget: RegularFileProperty

        @get:Internal abstract val rootDirectory: DirectoryProperty

        /** Written once every file passes, so a build whose inputs are unchanged skips the check. */
        @get:OutputFile abstract val result: RegularFileProperty

        @TaskAction fun check() {
            workers
                .classLoaderIsolation { classpath.from(parserClasspath) }
                .submit(ComposeVisibilityContractWork::class.java) {
                    sources.from(this@CheckComposeVisibilityContract.sources)
                    budget.set(this@CheckComposeVisibilityContract.budget)
                    rootDirectory.set(this@CheckComposeVisibilityContract.rootDirectory)
                    result.set(this@CheckComposeVisibilityContract.result)
                }
        }
    }

interface ComposeVisibilityContractParameters : WorkParameters {
    val sources: ConfigurableFileCollection
    val budget: RegularFileProperty
    val rootDirectory: DirectoryProperty
    val result: RegularFileProperty
}

abstract class ComposeVisibilityContractWork : WorkAction<ComposeVisibilityContractParameters> {
    override fun execute() {
        val root = parameters.rootDirectory.get().asFile
        val budget =
            parameters.budget
                .get()
                .asFile
                .readLines()
                .filter { it.isNotBlank() && !it.startsWith('#') }
                .associate { line ->
                    val (reason, count) = line.split('|').map(String::trim)
                    reason to count.toInt()
                }
        val files =
            parameters.sources.files
                .filter { it.readText().contains("@Composable") }
                .sortedBy { it.path }
        val reports =
            ComposeVisibilityContract.withParser { factory ->
                val texts = files.map { it.readText() }
                val windows = ComposeVisibilityContract.windowFunctions(factory, texts)
                files.zip(texts).map { (file, text) ->
                    file.relativeTo(root).invariantSeparatorsPath to
                        ComposeVisibilityContract.inspect(factory, text, windows)
                }
            }
        val failures =
            reports.flatMap { (path, report) ->
                report.findings.map { "$path:${it.line} ${it.function} ${it.rule}: ${it.condition}" } +
                    report.exemptions
                        .filter { it.rule !in budget }
                        .map {
                            "$path:${it.line} ${it.function} has a @StaticBranch without a known reason (${it.rule})"
                        }
            }
        val used = reports.flatMap { it.second.exemptions }.groupingBy { it.rule }.eachCount()
        val overBudget =
            used
                .filter { (reason, count) -> reason in budget && count > budget.getValue(reason) }
                .map { (reason, count) ->
                    "@StaticBranch($reason) is used $count times; config/compose/static-branch-budget.txt allows ${budget[reason]}"
                }
        if (failures.isNotEmpty() || overBudget.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine(
                        "Compose visibility contract failed. UI must not appear, disappear, or swap through a bare branch.",
                    )
                    appendLine(
                        "Use Presence (show/hide), Presence(value) (show while a value exists), or ContentSwap (replace)",
                    )
                    appendLine("from app.logdate.ui.motion, and PresenceArrangement.spacedBy around them.")
                    appendLine("See docs/reference/standards/compose-visibility.md.")
                    (failures + overBudget).forEach { appendLine(it) }
                },
            )
        }
        parameters.result
            .get()
            .asFile
            .writeText("${files.size} Compose files pass; @StaticBranch uses: ${used.toSortedMap()}\n")
    }
}

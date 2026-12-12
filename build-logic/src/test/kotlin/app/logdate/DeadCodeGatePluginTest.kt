package app.logdate

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * Applies `app.logdate.dead-code-gate` to the root of a real build: a Kotlin module with an unused
 * local or a deprecated call must fail to compile, one with the redundant `public` modifiers and
 * never-reassigned vars that generated code carries must still compile, and an Android application
 * must lint its libraries for unused resources.
 */
class DeadCodeGatePluginTest {
    private val project: File = createTempDirectory("dead-code-gate").toFile()

    init {
        project.resolve("settings.gradle.kts").writeText(
            """
            rootProject.name = "dead-code-gate-test"
            dependencyResolutionManagement {
                repositories {
                    google()
                    maven("https://maven-central.storage-download.googleapis.com/maven2/")
                    mavenCentral()
                }
            }
            include(":service", ":legacy", ":generated", ":app")
            """.trimIndent(),
        )
        project.resolve("gradle.properties").writeText("kotlin.compiler.execution.strategy=in-process\n")
        project.resolve("build.gradle.kts").writeText("""plugins { id("app.logdate.dead-code-gate") }""")
        listOf("service", "legacy", "generated", "app").forEach { project.resolve(it).mkdirs() }
        listOf("service", "legacy", "generated").forEach {
            project.resolve("$it/build.gradle.kts").writeText("""plugins { id("org.jetbrains.kotlin.jvm") }""")
        }
        project.resolve("service/src/main/kotlin/Greeting.kt").apply {
            parentFile.mkdirs()
            writeText(
                """
                fun greeting(name: String): String {
                    val forgotten = name.length
                    return "Hello, ${'$'}name"
                }
                """.trimIndent(),
            )
        }
        project.resolve("legacy/src/main/kotlin/Legacy.kt").apply {
            parentFile.mkdirs()
            writeText(
                """
                @Deprecated("Use welcome.")
                fun hello(): String = "Hello"

                fun caller(): String = hello()
                """.trimIndent(),
            )
        }
        project.resolve("generated/src/main/kotlin/Model.kt").apply {
            parentFile.mkdirs()
            writeText(
                """
                public class Model {
                    public fun label(): String {
                        var label = "model"
                        return label
                    }
                }
                """.trimIndent(),
            )
        }
        project.resolve("app/build.gradle.kts").writeText(
            """
            plugins { id("com.android.application") }

            android {
                namespace = "app.logdate.test"
                compileSdk = 36
            }

            tasks.register("describeLint") {
                val lines =
                    listOf(
                        "checkDependencies=" + android.lint.checkDependencies,
                        "errors=" + android.lint.error.sorted(),
                    )
                doLast { lines.forEach(::println) }
            }
            """.trimIndent(),
        )
    }

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner
            .create()
            .withProjectDir(project)
            .withTestKitDir(File(System.getProperty("logdate.testKitDir")))
            .withPluginClasspath()
            .withArguments(*arguments, "--stacktrace")

    @Test
    fun `an unused local fails the compilation that declares it`() {
        val output = runner(":service:compileKotlin").buildAndFail().output

        assertContains(output, Regex("""e: \S+/Greeting\.kt:2:9 Variable is unused\."""))
    }

    @Test
    fun `a deprecated call fails the compilation that makes it`() {
        val output = runner(":legacy:compileKotlin").buildAndFail().output

        assertContains(
            output,
            Regex("""e: \S+/Legacy\.kt:4:24 'fun hello\(\): String' is deprecated\. Use welcome\."""),
        )
    }

    @Test
    fun `redundant public modifiers and never-reassigned vars still compile`() {
        val result = runner(":generated:compileKotlin").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":generated:compileKotlin")?.outcome, result.output)
    }

    @Test
    fun `an application lints its libraries and fails on unused resources and ids`() {
        val output = runner(":app:describeLint").build().output

        assertContains(output, "checkDependencies=true")
        assertContains(output, "errors=[UnusedIds, UnusedResources]")
    }
}

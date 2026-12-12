package app.logdate

import org.gradle.api.Plugin
import org.gradle.api.Project

/** Registers `checkComposeVisibilityContract` on the root project for every client and app source set. */
class ComposeVisibilityPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val parser = project.configurations.create("composeVisibilityPsiCompiler") { isCanBeConsumed = false }
        project.dependencies.add(parser.name, kotlinCompilerEmbeddable(project))
        project.tasks.register("checkComposeVisibilityContract", CheckComposeVisibilityContract::class.java) {
            group = "verification"
            description = "Checks that Compose UI never appears, disappears, or swaps through a bare branch."
            parserClasspath.from(parser)
            budget.set(project.layout.projectDirectory.file("config/compose/static-branch-budget.txt"))
            rootDirectory.set(project.layout.projectDirectory)
            result.set(project.layout.buildDirectory.file("verifications/compose-visibility-contract.txt"))
            sources.from(
                project.fileTree(project.projectDir) {
                    include("client/**/src/**/*.kt", "app/**/src/**/*.kt")
                    exclude(
                        "**/build/**",
                        "**/src/*Test/**",
                        "**/src/test/**",
                        "**/src/androidTest/**",
                        "client/screenshot-scenes/**",
                    )
                },
            )
        }
    }
}

package app.logdate

import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.Disposable
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfiguration.Internals
import org.jetbrains.kotlin.psi.KtAnnotatedExpression
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtContainerNodeForControlStructureBody
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLambdaArgument
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtReturnExpression
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtSafeQualifiedExpression
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtWhenEntry
import org.jetbrains.kotlin.psi.KtWhenExpression

/**
 * Finds Compose UI that appears, disappears, or swaps through a bare branch.
 *
 * A branch statement that emits a composable on one path and nothing on another (`if (shown) { Banner() }`,
 * `error?.let { ErrorRow(it) }`) makes that UI pop in and out on the frame its state changes. A branch that
 * emits different composables on each path swaps them on one frame. Both are banned: visibility goes through
 * the shared presence primitives (which animate with the theme's motion scheme), and content swaps go through
 * `AnimatedContent`. Structural branches, such as a platform capability check, are recorded in the reviewed
 * allowlist with a reason.
 *
 * Emission is detected syntactically: a statement that calls an unqualified function whose name starts with an
 * uppercase letter emits UI, following Compose's naming convention for UI-emitting functions.
 */
object ComposeVisibilityContract {
    /** One banned branch. [condition] identifies the branch in the allowlist, independent of line numbers. */
    data class Finding(
        val function: String,
        val rule: String,
        val condition: String,
        val line: Int,
        val offset: Int = 0,
    )

    /**
     * Calls whose content lambda receives the animated target state; branching on it there is the point. The last two
     * are the canvas editor's: a surface that grows from a toolbar into a panel, and screens around the same slides.
     */
    private val animatedContentHosts =
        setOf("AnimatedContent", "Crossfade", "ContentSwap", "ControlSurface", "ScreensAroundSlides")

    private val presenceScopes = setOf("let", "also", "run", "apply", "takeIf", "takeUnless")

    /**
     * Composables that open their own window. The window manager animates a dialog, sheet, or popup in and out,
     * and wrapping one in a presence animation only keeps it on screen, still tappable, after it was dismissed.
     * So a branch that opens one is not a visibility toggle. Project composables whose body only opens one of
     * these count too; see [windowFunctions].
     */
    val windowPrimitives =
        setOf(
            "Dialog", "AlertDialog", "BasicAlertDialog", "DatePickerDialog", "TimePickerDialog", "DateRangePickerDialog",
            "ModalBottomSheet", "Popup", "DropdownMenu", "ExposedDropdownMenu", "DropdownMenuPopup", "PlatformSheet",
            "ModalWideNavigationRail", "DialogWindow", "Window", "Tray", "MenuBar",
        )

    /** Side effects are not UI: `if (recording) KeepScreenOnEffect()` has nothing to animate. */
    private fun isEffect(name: String) = name.endsWith("Effect") || name.endsWith("Handler") || name == "SideEffect"

    /**
     * Names of composables in [sources] that only open a window: every UI-emitting statement of the body is a
     * window primitive or another such composable (possibly behind a branch).
     */
    fun windowFunctions(
        factory: KtPsiFactory,
        sources: List<String>,
    ): Set<String> {
        val bodies =
            sources.flatMap { source ->
                PsiTreeUtil
                    .findChildrenOfType(factory.createFile(source), KtNamedFunction::class.java)
                    .filter { it.name?.firstOrNull()?.isUpperCase() == true && it.bodyBlockExpression != null }
                    .map { it.name!! to it.bodyBlockExpression!! }
            }
        val windows = windowPrimitives.toMutableSet()
        do {
            val before = windows.size
            bodies.forEach { (name, body) ->
                val emitted = emittedCalls(body)
                if (emitted.isNotEmpty() && emitted.all { it in windows }) windows += name
            }
        } while (windows.size != before)
        return windows
    }

    private fun emittedCalls(body: KtExpression?): List<String> =
        when (body) {
            null -> emptyList()
            // Preview stand-ins for a window are inline content that only exists in inspection mode.
            is KtAnnotatedExpression -> {
                val base = body.baseExpression
                val inspection = body.annotationEntries.any { it.text.contains("StaticBranchReason.Inspection") }
                if (inspection && base is KtIfExpression) emittedCalls(base.`else`) else emittedCalls(base)
            }
            is KtBlockExpression -> body.statements.flatMap { emittedCalls(it) }
            is KtIfExpression -> ifPaths(body).flatMap { emittedCalls(it) }
            is KtWhenExpression -> body.entries.flatMap { emittedCalls(it.expression) }
            is KtSafeQualifiedExpression ->
                (body.selectorExpression as? KtCallExpression)
                    ?.takeIf { it.calleeExpression?.text in presenceScopes }
                    ?.lambdaArguments
                    ?.singleOrNull()
                    ?.getLambdaExpression()
                    ?.bodyExpression
                    .let { emittedCalls(it) }
            is KtCallExpression -> {
                val name = body.calleeExpression?.text
                when {
                    name == null || !name.first().isUpperCase() || isEffect(name) -> emptyList()
                    // A box that only hosts windows is transparent to them.
                    name in transparentHosts ->
                        emittedCalls(body.lambdaArguments.lastOrNull()?.getLambdaExpression()?.bodyExpression).ifEmpty { listOf(name) }
                    else -> listOf(name)
                }
            }
            else -> emptyList()
        }

    private val transparentHosts = setOf("Box", "BoxWithConstraints", "key")

    @OptIn(ExperimentalCompilerApi::class, CoreEnvironmentDeprecation::class, Internals::class)
    fun <T> withParser(block: (KtPsiFactory) -> T): T {
        val disposable: Disposable = Disposer.newDisposable()
        try {
            val configuration =
                CompilerConfiguration().apply {
                    extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
                }
            val environment =
                KotlinCoreEnvironment.createForProduction(disposable, configuration, EnvironmentConfigFiles.JVM_CONFIG_FILES)
            return block(KtPsiFactory(environment.project))
        } finally {
            Disposer.dispose(disposable)
        }
    }

    fun inspect(source: String): List<Finding> = withParser { inspect(it, source, windowFunctions(it, listOf(source))).findings }

    /** What one file contributes: its banned branches and its `@StaticBranch` exemptions by reason. */
    data class Report(
        val findings: List<Finding>,
        val exemptions: List<Finding>,
    )

    fun inspect(
        factory: KtPsiFactory,
        source: String,
        windows: Set<String> = windowPrimitives,
    ): Report {
        val file = factory.createFile(source)
        val emits = { body: KtExpression? -> emittedCalls(body).any { it !in windows } }
        val lineOf = { element: PsiElement -> source.take(element.textOffset).count { it == '\n' } + 1 }
        val findings = mutableListOf<Finding>()

        PsiTreeUtil.findChildrenOfType(file, KtIfExpression::class.java).forEach { branch ->
            // An `else if` is classified with the chain it belongs to.
            if (branch.parent is KtContainerNodeForControlStructureBody && branch.parent.parent is KtIfExpression) return@forEach
            if (!isStatement(branch) || isExempt(branch)) return@forEach
            val paths = ifPaths(branch)
            val emitting = paths.count { emits(it) }
            if (emitting == 0) return@forEach
            val rule = if (emitting == paths.size) "branch-swap" else "branch-visibility"
            findings += Finding(functionName(branch), rule, normalize(branch.condition?.text.orEmpty()), lineOf(branch))
        }

        PsiTreeUtil.findChildrenOfType(file, KtWhenExpression::class.java).forEach { choice ->
            if (!isStatement(choice) || isExempt(choice)) return@forEach
            val bodies = choice.entries.map { it.expression }
            val emitting = bodies.count { emits(it) }
            if (emitting == 0) return@forEach
            val exhaustive = choice.elseExpression != null || choice.subjectExpression != null
            val rule = if (emitting == bodies.size && exhaustive) "branch-swap" else "branch-visibility"
            val subject = choice.subjectExpression?.text ?: choice.entries.joinToString(" | ") { it.conditions.joinToString { c -> c.text } }
            findings += Finding(functionName(choice), rule, normalize("when ($subject)"), lineOf(choice))
        }

        PsiTreeUtil.findChildrenOfType(file, KtSafeQualifiedExpression::class.java).forEach { safe ->
            val call = safe.selectorExpression as? KtCallExpression ?: return@forEach
            if (call.calleeExpression?.text !in presenceScopes) return@forEach
            if (!isStatement(safe) || isExempt(safe)) return@forEach
            val body = call.lambdaArguments.singleOrNull()?.getLambdaExpression()?.bodyExpression ?: return@forEach
            if (!emits(body)) return@forEach
            findings += Finding(functionName(safe), "branch-visibility", normalize("${safe.receiverExpression.text}?"), lineOf(safe))
        }
        // In a row or column spaced by `Arrangement.spacedBy`, a child that is growing from nothing already has its
        // full gap on its first frame, and keeps it until its last: the gap jumps. PresenceArrangement grows it.
        PsiTreeUtil.findChildrenOfType(file, KtCallExpression::class.java).forEach { container ->
            val name = container.calleeExpression?.text ?: return@forEach
            if (name !in spacedContainers) return@forEach
            val arrangement =
                container.valueArguments
                    .mapNotNull { it.getArgumentExpression() as? KtDotQualifiedExpression }
                    .firstOrNull { it.text.startsWith("Arrangement.spacedBy(") } ?: return@forEach
            val content = container.lambdaArguments.lastOrNull()?.getLambdaExpression()?.bodyExpression ?: return@forEach
            val animates =
                content.statements.any { statement ->
                    val call = (statement as? KtCallExpression) ?: (statement as? KtDotQualifiedExpression)?.selectorExpression as? KtCallExpression
                    call?.calleeExpression?.text in animatedChildren
                }
            if (animates) {
                findings += Finding(functionName(container), "spaced-presence", normalize(arrangement.text), lineOf(arrangement), arrangement.textOffset)
            }
        }

        // A return that leaves a screen composable or a navigation entry before it emits anything draws an empty frame
        // for as long as its condition holds: `state ?: return` or `if (id != requested) return@taggedEntry`.
        // The screen shows nothing, not even its loading state, and every gate above passes.
        PsiTreeUtil.findChildrenOfType(file, KtReturnExpression::class.java).forEach { exit ->
            val scope = returnScope(exit) ?: return@forEach
            val statement = scope.statements.firstOrNull { PsiTreeUtil.isAncestor(it, exit, false) } ?: return@forEach
            val later = scope.statements.dropWhile { it != statement }.drop(1)
            if (later.none { emits(it) }) return@forEach
            if (isExempt(statement) || isStaticBranch(exit, statement)) return@forEach
            findings += Finding(functionName(exit), "early-return", normalize(statement.text.lineSequence().first()), lineOf(exit))
        }

        // An annotated branch is not a bare statement, so the scans above skip it. Each needs a named reason.
        val exemptions =
            PsiTreeUtil.findChildrenOfType(file, KtAnnotatedExpression::class.java).mapNotNull { annotated ->
                val entry = annotated.annotationEntries.firstOrNull { it.shortName?.asString() == "StaticBranch" } ?: return@mapNotNull null
                val reason =
                    entry.valueArguments
                        .singleOrNull()
                        ?.getArgumentExpression()
                        ?.text
                        ?.substringAfterLast('.')
                        .orEmpty()
                Finding(functionName(annotated), reason.ifBlank { "missing-reason" }, normalize(annotated.baseExpression?.text?.lineSequence()?.first().orEmpty()), lineOf(annotated))
            }
        return Report(findings.sortedBy { it.line }, exemptions)
    }

    /** Calls whose content lambda is a navigation entry's body: a route that returns early there draws nothing. */
    private val entryHosts = setOf("entry", "taggedEntry")

    /**
     * The block that [exit] leaves, when that block draws UI: the body of a `@Composable` function for a plain
     * `return`, or a navigation entry's content lambda for `return@entry`. Returns from other lambdas, such as
     * `return@LaunchedEffect`, leave work rather than UI and are ignored.
     */
    private fun returnScope(exit: KtReturnExpression): KtBlockExpression? {
        val label = exit.getLabelName()
        if (label != null) {
            var lambda = PsiTreeUtil.getParentOfType(exit, KtLambdaExpression::class.java)
            while (lambda != null) {
                val host = hostCall(lambda)?.calleeExpression?.text?.substringAfterLast('.')
                if (host == label) return lambda.bodyExpression.takeIf { host in entryHosts }
                lambda = PsiTreeUtil.getParentOfType(lambda, KtLambdaExpression::class.java)
            }
            val function = PsiTreeUtil.getParentOfType(exit, KtNamedFunction::class.java)
            return function?.takeIf { it.name == label }?.let(::composableBody)
        }
        // An unlabeled return inside a lambda leaves the enclosing function only when the lambda is inline; inside
        // an entry lambda it is a compile error, so the enclosing named function is the scope either way.
        return PsiTreeUtil.getParentOfType(exit, KtNamedFunction::class.java)?.let(::composableBody)
    }

    /** True when [exit] sits in a branch marked `@StaticBranch`, whose condition never changes on screen. */
    private fun isStaticBranch(
        exit: KtReturnExpression,
        statement: KtExpression,
    ): Boolean {
        var element: PsiElement? = exit
        while (element != null && element != statement.parent) {
            val annotated = element as? KtAnnotatedExpression
            if (annotated?.annotationEntries?.any { it.shortName?.asString() == "StaticBranch" } == true) return true
            element = element.parent
        }
        return false
    }

    /**
     * The body of a composable that stands for a whole screen, named `*Screen` or `*Route`. Smaller composables,
     * such as an optional settings row that draws nothing without data, may return early: the screen around
     * them still draws.
     */
    private fun composableBody(function: KtNamedFunction): KtBlockExpression? =
        function.bodyBlockExpression?.takeIf {
            val name = function.name.orEmpty()
            (name.endsWith("Screen") || name.endsWith("Route")) &&
                function.annotationEntries.any { entry -> entry.shortName?.asString() == "Composable" }
        }

    private val spacedContainers = setOf("Column", "Row", "FlowRow", "FlowColumn")

    private val animatedChildren = setOf("Presence", "ContentSwap", "AnimatedVisibility", "AnimatedContent", "Crossfade")

    private fun ifPaths(branch: KtIfExpression): List<KtExpression?> {
        val paths = mutableListOf<KtExpression?>(branch.then)
        var next: KtExpression? = branch.`else`
        while (true) {
            if (next is KtIfExpression) {
                paths += next.then
                next = next.`else`
            } else {
                paths += next
                return paths
            }
        }
    }

    /** True when [expression] is a statement whose value is discarded, which is how composables emit. */
    private fun isStatement(expression: KtExpression): Boolean {
        val block = expression.parent as? KtBlockExpression ?: return false
        if (block.statements.lastOrNull() != expression) return true
        // The last statement of a block can be the block's value.
        return when (val owner = block.parent) {
            is KtNamedFunction -> true
            // In a composable content lambda the value is Unit; in `remember { if (a) X() else Y() }` it is kept.
            is KtFunctionLiteral -> {
                val host = (owner.parent as? KtLambdaExpression)?.let(::hostCall)
                val hostName = host?.calleeExpression?.text?.substringAfterLast('.') ?: return true
                hostName !in valueProducers
            }
            // A branch body's value is the branch's value, so it is discarded only when the branch's is.
            is KtContainerNodeForControlStructureBody -> (owner.parent as? KtIfExpression)?.let(::outermostIf)?.let(::isStatement) ?: false
            is KtWhenEntry -> isStatement(owner.parent as KtWhenExpression)
            else -> false
        }
    }

    private fun outermostIf(branch: KtIfExpression): KtIfExpression {
        var current = branch
        while (current.parent is KtContainerNodeForControlStructureBody && current.parent.parent is KtIfExpression) {
            current = current.parent.parent as KtIfExpression
        }
        return current
    }

    private val valueProducers =
        setOf(
            "remember", "rememberSaveable", "derivedStateOf", "mutableStateOf", "lazy", "map", "mapNotNull", "flatMap",
            "mapIndexed", "associate", "associateWith", "buildList", "buildString", "fold", "filter", "first", "firstOrNull",
            "getOrElse", "getOrPut", "runCatching", "produceState", "async", "withContext",
        )

    private fun isExempt(expression: KtExpression): Boolean {
        // Branching on the target state inside an animated-content host is the sanctioned swap.
        val block = expression.parent as? KtBlockExpression ?: return false
        val lambda = (block.parent as? KtFunctionLiteral)?.parent as? KtLambdaExpression
        val host = lambda?.let(::hostCall)?.calleeExpression?.text?.substringAfterLast('.')
        if (host in animatedContentHosts) return true
        // Previews pick fixtures with branches; they never change at runtime.
        val function = PsiTreeUtil.getParentOfType(expression, KtNamedFunction::class.java)
        return function?.annotationEntries?.any { it.shortName?.asString()?.endsWith("Preview") == true } == true
    }

    private fun hostCall(lambda: KtLambdaExpression): KtCallExpression? =
        when (val parent = lambda.parent) {
            is KtLambdaArgument -> parent.parent as? KtCallExpression
            is KtValueArgument -> parent.parent?.parent as? KtCallExpression
            else -> null
        }

    private fun isStatementPosition(expression: KtExpression): Boolean = expression.parent !is KtValueArgument

    private fun functionName(element: PsiElement): String =
        PsiTreeUtil.getParentOfType(element, KtNamedFunction::class.java)?.name ?: "<top-level>"

    fun normalize(text: String): String = text.replace(Regex("\\s+"), " ").trim().replace('|', '/')
}

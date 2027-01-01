package app.logdate

import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfiguration.Internals
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtValueArgument

/** Enforces shared settings layout, typography, icon, card, scaffold, and row controls. */
object SettingsUiContract {
    /** Narrowly allowlisted hardware pairing wizard that owns its own chrome and spacing. */
    private val v2Allowlist = setOf("WatchSetupContent.kt")

    private val layouts = setOf("Column", "Row", "MaterialContainer")
    private val rows =
        setOf(
            "SettingsRow",
            "SettingsChoiceItem",
            "SimpleSettingsItem",
            "SettingsNavigationItem",
            "SettingsDestructiveItem",
            "ToggleSettingsItem",
            "LinkedToggleSettingsItem",
            "ExportDataItem",
            "ImportBackupItem",
        )
    private val rawCards = setOf("Card", "ElevatedCard", "OutlinedCard")
    private val rawScaffolds = setOf("Scaffold", "TopAppBar", "LargeTopAppBar", "LargeFlexibleTopAppBar")
    private val bannedTypography = setOf("bodySmall", "labelSmall", "titleSmall")
    private val interactiveModifiers =
        setOf("clickable", "clickableButton", "toggleable", "selectable", "triStateToggleable", "combinedClickable")
    private val interactiveControls =
        setOf("Button", "OutlinedButton", "TextButton", "FilledTonalButton", "ElevatedButton", "IconButton", "SettingsSwitch", "Checkbox")
    private val numericDpRegex = Regex("""^\d+(\.\d+)?\.dp$""")
    private val nonRoundedIconPrefixes =
        listOf(
            "Icons.Outlined.",
            "Icons.Filled.",
            "Icons.Default.",
            "Icons.AutoMirrored.Outlined.",
            "Icons.AutoMirrored.Filled.",
        )

    @OptIn(
        ExperimentalCompilerApi::class,
        CoreEnvironmentDeprecation::class,
        Internals::class,
    )
    fun inspect(
        source: String,
        fileName: String = "",
    ): List<Int> {
        val disposable = Disposer.newDisposable()
        try {
            val configuration =
                CompilerConfiguration().apply {
                    extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
                }
            val environment =
                KotlinCoreEnvironment.createForProduction(
                    disposable,
                    configuration,
                    EnvironmentConfigFiles.JVM_CONFIG_FILES,
                )
            val file = KtPsiFactory(environment.project).createFile(source)
            val aliases =
                file.importDirectives
                    .mapNotNull { directive ->
                        directive.aliasName?.let { it to directive.importedFqName!!.shortName().asString() }
                    }.toMap()
            val name = { call: KtCallExpression ->
                call.calleeExpression
                    ?.text
                    ?.substringAfterLast('.')
                    ?.let { aliases[it] ?: it }
            }
            val calls = PsiTreeUtil.findChildrenOfType(file, KtCallExpression::class.java)
            val dotExprs = PsiTreeUtil.findChildrenOfType(file, KtDotQualifiedExpression::class.java)
            val settingsImplementation =
                fileName in setOf("ExportOptionsBottomSheet.kt", "RestoreBottomSheet.kt") ||
                    file.packageFqName
                        .asString()
                        .split('.')
                        .contains("settings") ||
                    calls.any { name(it) in setOf("SettingsScaffold", "SettingsGridScaffold", "SettingsSection") }
            val duplicatedRows =
                if (settingsImplementation) {
                    calls.filter { name(it) in setOf("ListItem", "Switch", "RadioButton") }
                } else {
                    emptyList()
                }
            val v2Violations: List<PsiElement> =
                if (settingsImplementation && fileName !in v2Allowlist) {
                    rawDpSpacing(calls, name) +
                        typographyViolations(dotExprs, calls) +
                        nonRoundedIcons(dotExprs) +
                        rawCardCalls(calls, name) +
                        passiveRows(calls, name) +
                        rawScaffoldCalls(calls, name)
                } else {
                    emptyList()
                }
            val violations: List<PsiElement> =
                wrappedRows(calls, name) + ungroupedCards(calls, name) + duplicatedRows +
                    typographyOverrides(calls, name) + standaloneActions(calls, name) + v2Violations
            return violations.map { source.take(it.textOffset).count { character -> character == '\n' } + 1 }.distinct().sorted()
        } finally {
            Disposer.dispose(disposable)
        }
    }

    private fun rawDpSpacing(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<PsiElement> =
        calls.filter { call ->
            val callee = name(call)
            val isPaddingOrGap = callee == "padding" || callee == "spacedBy"
            val isSpacerHeight =
                callee == "height" &&
                    generateSequence(call.parent) { it.parent }
                        .takeWhile { it !is KtLambdaExpression }
                        .any { it is KtCallExpression && name(it) == "Spacer" }
            if (!isPaddingOrGap && !isSpacerHeight) return@filter false
            call.valueArguments.any { arg ->
                val exprText =
                    arg
                        .getArgumentExpression()
                        ?.text
                        ?.trim()
                        .orEmpty()
                numericDpRegex.matches(exprText)
            }
        }

    private fun typographyViolations(
        dotExprs: Collection<KtDotQualifiedExpression>,
        calls: Collection<KtCallExpression>,
    ): List<PsiElement> {
        val styleRefs =
            dotExprs.filter { expr ->
                val selector = expr.selectorExpression?.text ?: return@filter false
                val receiver = expr.receiverExpression.text
                val isBannedTextStyle =
                    selector in bannedTypography &&
                        (receiver == "typography" || receiver.endsWith(".typography")) &&
                        !isInsideSettingsSubsection(expr)
                val isBoldWeight = selector == "Bold" && (receiver == "FontWeight" || receiver.endsWith(".FontWeight"))
                isBannedTextStyle || isBoldWeight
            }
        val fontSizeArgs =
            calls.flatMap { call ->
                call.valueArguments.filter { it.getArgumentName()?.asName?.asString() == "fontSize" }
            }
        return styleRefs + fontSizeArgs
    }

    private fun isInsideSettingsSubsection(element: PsiElement): Boolean =
        generateSequence(element.parent) { it.parent }
            .filterIsInstance<KtNamedFunction>()
            .any { it.name == "SettingsSubsection" }

    private fun nonRoundedIcons(dotExprs: Collection<KtDotQualifiedExpression>): List<PsiElement> =
        dotExprs.filter { expr ->
            val text = expr.text.replace("\\s+".toRegex(), "")
            val isPrefixMatch = nonRoundedIconPrefixes.any { text.startsWith(it) }
            // Only flag the outermost Icons.<Variant>.<Name> expression, not parent receivers.
            isPrefixMatch && expr.parent !is KtDotQualifiedExpression
        }

    private fun rawCardCalls(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<PsiElement> = calls.filter { name(it) in rawCards }

    private fun rawScaffoldCalls(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<PsiElement> = calls.filter { name(it) in rawScaffolds }

    private fun passiveRows(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<PsiElement> {
        val passiveSimple =
            calls.filter { name(it) == "SimpleSettingsItem" }.filter { call ->
                val onClickArg = namedOrPositionalArg(call, "onClick", 3)
                val hasClick = onClickArg != null && onClickArg.getArgumentExpression()?.text?.trim() != "null"
                val actionArg = namedOrPositionalArg(call, "action", 6) ?: call.lambdaArguments.singleOrNull()
                val hasAction = actionArg != null && !isEmptyLambda(actionArg)
                !hasClick && !hasAction
            }
        val passiveSettingsRow =
            calls.filter { name(it) == "SettingsRow" }.filter { call ->
                val modifierText =
                    call.valueArguments
                        .firstOrNull { it.getArgumentName()?.asName?.asString() == "modifier" }
                        ?.text
                        .orEmpty()
                val hasInteractiveModifier = interactiveModifiers.any { Regex("""\b$it\b""").containsMatchIn(modifierText) }
                val trailingArg = call.valueArguments.firstOrNull { it.getArgumentName()?.asName?.asString() == "trailingContent" }
                val hasTrailing = trailingArg != null && !isEmptyLambda(trailingArg)
                val nestedInteractive =
                    PsiTreeUtil
                        .findChildrenOfType(call, KtCallExpression::class.java)
                        .any { name(it) in interactiveControls }
                !hasInteractiveModifier && !hasTrailing && !nestedInteractive
            }
        return passiveSimple + passiveSettingsRow
    }

    private fun namedOrPositionalArg(
        call: KtCallExpression,
        argName: String,
        positionalIndex: Int,
    ): KtValueArgument? =
        call.valueArguments.firstOrNull { it.getArgumentName()?.asName?.asString() == argName }
            ?: call.valueArguments
                .takeIf { args -> args.none { it.getArgumentName() != null } }
                ?.getOrNull(positionalIndex)

    private fun isEmptyLambda(arg: KtValueArgument): Boolean {
        val lambda = arg.getArgumentExpression() as? KtLambdaExpression ?: return false
        return lambda.bodyExpression?.statements.isNullOrEmpty()
    }

    private fun wrappedRows(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<KtCallExpression> =
        calls.filter { name(it) == "SettingsSection" }.flatMap { section ->
            section.valueArguments
                .mapNotNull { it.getArgumentExpression() as? KtLambdaExpression }
                .flatMap { it.bodyExpression?.statements.orEmpty() }
                .filterIsInstance<KtCallExpression>()
                .filter { name(it) in layouts }
                .filter { wrapper ->
                    PsiTreeUtil.findChildrenOfType(wrapper, KtCallExpression::class.java).count { name(it) in rows } > 1
                }
        }

    private fun ungroupedCards(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<KtCallExpression> =
        calls
            .filter { name(it) in setOf("Card", "ElevatedCard", "OutlinedCard", "MaterialCard") }
            .filter { card ->
                PsiTreeUtil.findChildrenOfType(card, KtCallExpression::class.java).count { row ->
                    name(row) in rows &&
                        generateSequence(row.parent) { it.parent }
                            .takeWhile { it != card }
                            .none { it is KtCallExpression && name(it) == "SettingsSection" }
                } > 1
            }

    private val formInputs =
        setOf(
            "TextField",
            "OutlinedTextField",
            "FilledTextField",
            "Slider",
            "RangeSlider",
            "DatePicker",
            "TimePicker",
            "TimeInput",
        )

    private fun standaloneActions(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<KtCallExpression> {
        val formSections =
            calls
                .filter {
                    name(it) in formInputs
                }.mapNotNull(::enclosingCall)
                .filter { name(it) == "SettingsSection" }
                .toSet()
        return calls.filter { call ->
            val owner = enclosingCall(call)
            name(call) in setOf("Button", "OutlinedButton", "TextButton", "FilledTonalButton", "ElevatedButton", "IconButton") &&
                owner?.let(name) == "SettingsSection" &&
                owner !in formSections
        }
    }

    private fun enclosingCall(call: KtCallExpression): KtCallExpression? =
        generateSequence(call.parent) { it.parent }.filterIsInstance<KtCallExpression>().firstOrNull()

    private fun typographyOverrides(
        calls: Collection<KtCallExpression>,
        name: (KtCallExpression) -> String?,
    ): List<KtCallExpression> =
        calls.filter { name(it) == "SettingsRow" }.flatMap { row ->
            row.valueArguments
                .filter { it.getArgumentName()?.asName?.asString() == "supportingContent" }
                .mapNotNull { it.getArgumentExpression() }
                .flatMap { PsiTreeUtil.findChildrenOfType(it, KtCallExpression::class.java) }
                .filter { call ->
                    name(call) == "Text" && call.valueArguments.any { it.getArgumentName()?.asName?.asString() == "style" }
                }
        }
}

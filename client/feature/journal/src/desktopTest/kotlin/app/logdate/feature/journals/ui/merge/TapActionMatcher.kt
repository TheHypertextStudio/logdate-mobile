package app.logdate.feature.journals.ui.merge

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher

/** The control whose tap a screen reader announces as [label]. */
internal fun hasTapAction(label: String): SemanticsMatcher =
    SemanticsMatcher("a tap does '$label'") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

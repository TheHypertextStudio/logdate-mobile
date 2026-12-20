package app.logdate.client.sharing

/**
 * One stats summary destined for a single shareable card.
 *
 * Field naming follows what the renderer draws, not what the data layer holds: every string
 * is already localized by the time it reaches this object so the renderer never has to know
 * about resources or compose context.
 *
 * @property title The rewind's user-facing title (a synthesized line, never a template).
 * @property subtitle A short context line under the title — typically the date range.
 * @property counters Numeric stats drawn as big-number blocks (entries, photos, people…).
 * @property highlights Short prose lines drawn beneath the counters (leading theme, where).
 * @property accentSeed Per-card hue seed so consecutive summaries don't look identical.
 * @property closingNote Optional closing reflection line rendered on the card; empty when none is set.
 */
data class RewindStatsSummary(
    val title: String,
    val subtitle: String,
    val counters: List<Counter>,
    val highlights: List<Highlight>,
    val accentSeed: Int = 0,
    val photoUris: List<String> = emptyList(),
    val closingNote: String = "",
    val annualEdition: Boolean = false,
) {
    data class Counter(
        val label: String,
        val count: Int,
    )

    data class Highlight(
        val heading: String,
        val value: String,
    )
}

/**
 * Outcome of rendering a [RewindStatsSummary] into a shareable media asset.
 */
sealed interface SummaryRenderResult {
    data class Rendered(
        val contentUri: String,
    ) : SummaryRenderResult

    data object Unsupported : SummaryRenderResult

    data object EmptyContent : SummaryRenderResult

    data class Failed(
        val reason: String,
    ) : SummaryRenderResult
}

/**
 * Renders a [RewindStatsSummary] as a styled bitmap that can be attached to a share intent.
 *
 * Mirrors the [RewindQuoteCardRenderer] pattern: implementations are platform-specific and
 * return a [SummaryRenderResult] indicating either a content URI string the platform's share
 * sheet can attach as media, or why no asset was produced. Callers should fall back to the
 * plain-text share path when the result is not [SummaryRenderResult.Rendered].
 */
interface RewindStatsSummaryRenderer {
    suspend fun render(summary: RewindStatsSummary): SummaryRenderResult
}

/**
 * No-op renderer for platforms that don't yet have a stats summary renderer. Always returns
 * [SummaryRenderResult.Unsupported] so callers fall back to the plain-text share path.
 */
object NoOpRewindStatsSummaryRenderer : RewindStatsSummaryRenderer {
    override suspend fun render(summary: RewindStatsSummary): SummaryRenderResult = SummaryRenderResult.Unsupported
}

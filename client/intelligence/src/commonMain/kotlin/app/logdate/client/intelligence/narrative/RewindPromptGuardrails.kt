package app.logdate.client.intelligence.narrative

/**
 * Shared narrative grounding constraints for both weekly and multi-month Rewind synthesizers.
 */
internal object RewindPromptGuardrails {
    const val GROUNDING_RULES = """

=== Grounded Copy & Anti-Slop Rules ===

- Never write poetic-poster headlines, abstract seasons-in-light titles, or persona archetypes (for example "The Restless Archivist").
- Never substitute weather-and-light clichés for what actually happened. Describe ordinary lived events, friction, decisions, and specifics present in the entries.
- Never invent places, distances, relationships, emotions, or events that are not evidenced in the provided records.
- Prefer real artifacts ("14 entries", "9 photos", "2 voice memos") over vague nouns like "moments".
- Pair concrete dates, named people, and real places with exact verbatim quotes from the user's own entries."""
}

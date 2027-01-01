package app.logdate.feature.core.settings.account.migration

import kotlin.test.Test
import kotlin.test.assertEquals

class BlueskyMigrationSummaryTest {
    @Test
    fun `formatMigrationBytes formats readable units`() {
        assertEquals("0 B", formatMigrationBytes(0))
        assertEquals("512 B", formatMigrationBytes(512))
        assertEquals("2 KB", formatMigrationBytes(2_048))
        assertEquals("12.5 MB", formatMigrationBytes((12.5 * 1024 * 1024).toLong()))
        assertEquals("1.5 GB", formatMigrationBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `summarizeMovedContent groups Atmosphere collections and media cleanly`() {
        val summary =
            summarizeMovedContent(
                collectionCounts =
                    mapOf(
                        "app.bsky.feed.post" to 80,
                        "blue.flashes.post" to 2,
                        "social.grain.gallery" to 12,
                        "site.standard.document" to 3,
                        "app.bsky.graph.follow" to 50,
                        "app.bsky.actor.profile" to 1,
                        "app.bsky.feed.like" to 3,
                        "com.example.custom" to 4,
                    ),
                importedRecords = 155,
                importedBlobs = 14,
            )

        assertEquals(
            listOf(
                MovedCategorySummary(
                    MovedCategoryKind.POSTS,
                    count = 82,
                    details = listOf(MovedCategoryDetail.BLUESKY_POSTS, MovedCategoryDetail.COMPATIBLE_FEEDS),
                ),
                MovedCategorySummary(
                    MovedCategoryKind.PHOTOS_AND_GALLERIES,
                    count = 12,
                    details = listOf(MovedCategoryDetail.GALLERIES),
                ),
                MovedCategorySummary(MovedCategoryKind.MEDIA_ONLY, count = 14),
                MovedCategorySummary(
                    MovedCategoryKind.ARTICLES_AND_WRITING,
                    count = 3,
                    details = listOf(MovedCategoryDetail.ARTICLES),
                ),
                MovedCategorySummary(
                    MovedCategoryKind.PROFILE_AND_CONNECTIONS,
                    count = 54,
                    details =
                        listOf(
                            MovedCategoryDetail.FOLLOWS,
                            MovedCategoryDetail.PROFILE_DETAILS,
                            MovedCategoryDetail.LIKES,
                        ),
                ),
                MovedCategorySummary(MovedCategoryKind.OTHER_ATMOSPHERE, count = 4),
            ),
            summary,
        )
    }

    @Test
    fun `summarizeMovedContent falls back to generic items and media when counts are empty`() {
        val summary = summarizeMovedContent(collectionCounts = emptyMap(), importedRecords = 20, importedBlobs = 5)
        assertEquals(
            listOf(
                MovedCategorySummary(MovedCategoryKind.MEDIA_ONLY, count = 5),
                MovedCategorySummary(MovedCategoryKind.OTHER_ATMOSPHERE, count = 20),
            ),
            summary,
        )
    }
}

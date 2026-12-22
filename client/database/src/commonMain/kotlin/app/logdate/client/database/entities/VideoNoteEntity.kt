package app.logdate.client.database.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Entity(
    tableName = "video_notes",
    foreignKeys = [
        ForeignKey(
            entity = PlaceEntity::class,
            parentColumns = ["id"],
            childColumns = ["place_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("place_id"),
        Index("latitude", "longitude"),
        Index("created"),
    ],
)
data class VideoNoteEntity(
    val contentUri: String,
    /**
     * Duration of the video in milliseconds.
     */
    val durationMs: Long? = null,
    @PrimaryKey
    override val uid: Uuid = Uuid.random(),
    override val lastUpdated: Instant,
    override val created: Instant,
    override val syncVersion: Long = 0,
    override val lastSynced: Instant? = null,
    override val deletedAt: Instant? = null,
    override val latitude: Double? = null,
    override val longitude: Double? = null,
    override val altitude: Double? = null,
    @ColumnInfo(name = "location_accuracy")
    override val locationAccuracy: Float? = null,
    @ColumnInfo(name = "place_id")
    override val placeId: Uuid? = null,
    @ColumnInfo(name = "time_zone_id")
    override val timeZoneId: String? = null,
    @ColumnInfo(name = "captured_on")
    override val capturedOn: String? = null,
    @ColumnInfo(name = "captured_during")
    override val capturedDuring: String? = null,
    @ColumnInfo(name = "location_metadata")
    override val locationMetadata: String? = null,
    /** "Framed" or "EdgeToEdge", the same values a photo stores. */
    @ColumnInfo(defaultValue = "'EdgeToEdge'")
    val presentation: String = "EdgeToEdge",
    /** What the picture shows, for people who can't see it. */
    @ColumnInfo(name = "alt_text", defaultValue = "''")
    val altText: String = "",
) : GenericNoteData()

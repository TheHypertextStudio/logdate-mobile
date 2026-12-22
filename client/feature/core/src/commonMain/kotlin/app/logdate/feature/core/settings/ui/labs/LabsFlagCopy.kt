package app.logdate.feature.core.settings.ui.labs

import app.logdate.client.datastore.featureflags.FeatureFlag
import logdate.client.feature.core.generated.resources.Res
import logdate.client.feature.core.generated.resources.labs_activity_awareness_description
import logdate.client.feature.core.generated.resources.labs_activity_awareness_title
import logdate.client.feature.core.generated.resources.labs_canvas_editor_description
import logdate.client.feature.core.generated.resources.labs_canvas_editor_title
import logdate.client.feature.core.generated.resources.labs_cloud_plans_description
import logdate.client.feature.core.generated.resources.labs_cloud_plans_title
import logdate.client.feature.core.generated.resources.labs_identity_recovery_key_description
import logdate.client.feature.core.generated.resources.labs_identity_recovery_key_title
import logdate.client.feature.core.generated.resources.labs_people_description
import logdate.client.feature.core.generated.resources.labs_people_title
import logdate.client.feature.core.generated.resources.labs_printing_description
import logdate.client.feature.core.generated.resources.labs_printing_title
import logdate.client.feature.core.generated.resources.labs_stickers_description
import logdate.client.feature.core.generated.resources.labs_stickers_title
import logdate.client.feature.core.generated.resources.labs_storage_cleanup_description
import logdate.client.feature.core.generated.resources.labs_storage_cleanup_title
import logdate.client.feature.core.generated.resources.labs_watch_experience_description
import logdate.client.feature.core.generated.resources.labs_watch_experience_title
import org.jetbrains.compose.resources.StringResource

/** The title and description Labs shows for a flag. */
internal data class LabsFlagCopy(
    val title: StringResource,
    val description: StringResource,
)

/**
 * The Labs wording for this flag, or `null` for a flag Labs does not offer.
 *
 * Labs offers only the flags listed here. The recovery phrase flag has wording too, but it is on by default, so Labs does not list it.
 * Every other flag, including the ones other features keep off while they are built, stays out of
 * Labs until someone adds wording for it.
 */
internal fun FeatureFlag.labsCopy(): LabsFlagCopy? =
    when (this) {
        FeatureFlag.PEOPLE -> {
            LabsFlagCopy(
                title = Res.string.labs_people_title,
                description = Res.string.labs_people_description,
            )
        }

        FeatureFlag.WATCH_EXPERIENCE_V2 -> {
            LabsFlagCopy(
                title = Res.string.labs_watch_experience_title,
                description = Res.string.labs_watch_experience_description,
            )
        }

        FeatureFlag.ACTIVITY_AWARENESS -> {
            LabsFlagCopy(
                title = Res.string.labs_activity_awareness_title,
                description = Res.string.labs_activity_awareness_description,
            )
        }

        FeatureFlag.IDENTITY_RECOVERY_KEY -> {
            LabsFlagCopy(
                title = Res.string.labs_identity_recovery_key_title,
                description = Res.string.labs_identity_recovery_key_description,
            )
        }

        FeatureFlag.CLOUD_PLANS -> {
            LabsFlagCopy(
                title = Res.string.labs_cloud_plans_title,
                description = Res.string.labs_cloud_plans_description,
            )
        }

        FeatureFlag.STORAGE_CLEANUP -> {
            LabsFlagCopy(
                title = Res.string.labs_storage_cleanup_title,
                description = Res.string.labs_storage_cleanup_description,
            )
        }

        FeatureFlag.STICKERS -> {
            LabsFlagCopy(
                title = Res.string.labs_stickers_title,
                description = Res.string.labs_stickers_description,
            )
        }

        FeatureFlag.CANVAS_EDITOR -> {
            LabsFlagCopy(
                title = Res.string.labs_canvas_editor_title,
                description = Res.string.labs_canvas_editor_description,
            )
        }

        FeatureFlag.PRINTING -> {
            LabsFlagCopy(
                title = Res.string.labs_printing_title,
                description = Res.string.labs_printing_description,
            )
        }

        else -> {
            null
        }
    }

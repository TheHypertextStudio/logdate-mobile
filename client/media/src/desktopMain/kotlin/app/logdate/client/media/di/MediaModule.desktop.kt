package app.logdate.client.media.di

import app.logdate.client.media.DesktopMediaManager
import app.logdate.client.media.DesktopMediaSizeReader
import app.logdate.client.media.MediaCleaner
import app.logdate.client.media.MediaDetailsReader
import app.logdate.client.media.MediaManager
import app.logdate.client.media.MediaManagerDetailsReader
import app.logdate.client.media.MediaSizeReader
import app.logdate.client.media.MediaSizes
import app.logdate.client.media.NoOpMediaCleaner
import app.logdate.client.media.audio.transcription.DesktopTranscriptionManager
import app.logdate.client.media.audio.transcription.TranscriptionManager
import app.logdate.client.media.display.RemoteDisplayManager
import app.logdate.client.media.display.UnavailableRemoteDisplayManager
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.StoredMediaReferences
import app.logdate.client.media.storage.desktopMediaFileResolver
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Module that exposes handles for interacting with OS-specific media library APIs.
 */
actual val mediaModule: Module =
    module {
        factory {
            val manager = get<MediaManager>()
            app.logdate.client.media.ManagedMediaImporter(
                manager,
                app.logdate.client.media
                    .StreamingManagedMediaImportSource(manager, System.getProperty("java.io.tmpdir")),
            )
        }
        // Include the audio module only
        includes(audioModule)

        // Media manager
        single { desktopMediaFileResolver() }
        single<StoredMediaReferences> { get<MediaFileResolver>() }
        single<MediaManager> { DesktopMediaManager(get()) }
        single<MediaSizeReader> { DesktopMediaSizeReader(get()) }
        single { MediaSizes(get()) }
        single<MediaDetailsReader> { MediaManagerDetailsReader(get()) }
        single<MediaCleaner> { NoOpMediaCleaner }

        // Transcription manager for desktop
        single<TranscriptionManager> {
            DesktopTranscriptionManager(get(), repository = { get() })
        }

        single<RemoteDisplayManager> { UnavailableRemoteDisplayManager() }
    }

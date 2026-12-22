package app.logdate.client.media.di

import app.logdate.client.datastore.LogdatePreferencesDataSource
import app.logdate.client.datastore.featureflags.FeatureFlag
import app.logdate.client.datastore.featureflags.FeatureFlagStore
import app.logdate.client.media.audio.AndroidAudioDurationResolver
import app.logdate.client.media.audio.AndroidAudioPlaybackManager
import app.logdate.client.media.audio.AndroidAudioRecordingManager
import app.logdate.client.media.audio.AndroidAudioStorage
import app.logdate.client.media.audio.AndroidRecordingServiceController
import app.logdate.client.media.audio.AudioDurationResolver
import app.logdate.client.media.audio.AudioPlaybackManager
import app.logdate.client.media.audio.AudioRecordingManager
import app.logdate.client.media.audio.AudioStorage
import app.logdate.client.media.audio.QuietSaveNotifier
import app.logdate.client.media.audio.RecordingDraftLifecycle
import app.logdate.client.media.audio.RecordingDraftSession
import app.logdate.client.media.audio.RecordingServiceController
import app.logdate.client.media.audio.RecordingSessionOptions
import app.logdate.client.media.audio.SpeechFeatureProviderLoader
import app.logdate.client.media.audio.SpeechModelLoadDispatcher
import app.logdate.client.media.audio.tagging.AudioTaggingService
import app.logdate.client.media.audio.tagging.InstallTimeAudioTaggingService
import app.logdate.client.media.audio.transcription.InstallTimeTranscriptionService
import app.logdate.client.media.audio.transcription.TranscriptionService
import app.logdate.client.media.device.AndroidAudioRouteRepository
import app.logdate.client.media.device.AudioRouteRepository
import app.logdate.client.media.storage.MediaFileResolver
import app.logdate.client.media.storage.playableUri
import app.logdate.client.media.video.VideoCaptions
import app.logdate.client.media.video.videoHasSound
import app.logdate.client.repository.account.AccountRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

/**
 * Android implementation of audio module
 */
actual val audioModule: Module =
    module {
        single<AudioStorage> { AndroidAudioStorage(androidContext()) }
        single<AudioPlaybackManager> { AndroidAudioPlaybackManager(androidContext(), get(), mediaFiles = get()) }
        single<AudioDurationResolver> { AndroidAudioDurationResolver(androidContext(), mediaFiles = get()) }
        single<AudioRouteRepository> { AndroidAudioRouteRepository(androidContext()) }
        single { QuietSaveNotifier(androidContext()) }
        single {
            RecordingSessionOptions(
                crashSafe = true,
                holdWakeLock = true,
                pauseOnInterruption = true,
                excludeIncompleteFromBackup = true,
            )
        }
        single<RecordingServiceController> { AndroidRecordingServiceController(androidContext(), get()) }
        factory<RecordingDraftLifecycle> {
            val accounts = get<AccountRepository>()
            RecordingDraftSession(get()) {
                accounts.currentAccount
                    .first()
                    ?.id
                    ?.toString() ?: "anonymous"
            }
        }
        single<AudioRecordingManager> {
            val preferences = get<LogdatePreferencesDataSource>()
            val flags = get<FeatureFlagStore>()
            val notifier = get<QuietSaveNotifier>()
            AndroidAudioRecordingManager(
                audioStorage = get(),
                transcriptionRepository = get(),
                audioTaggingService = get(),
                audioTagRepository = get(),
                audioRouteRepository = get(),
                serviceController = get(),
                draftSession = get(),
                quietSaveEnabled = { flags.isEnabled(FeatureFlag.QUIET_SAVE) && preferences.observeQuietSaveEnabled().first() },
                onQuietSave = notifier::saved,
            )
        }

        singleOf(::SpeechFeatureProviderLoader)
        single { SpeechModelLoadDispatcher.background() }

        // Core on-device speech ships as an install-time feature split. The facade
        // keeps the base module independent of Sherpa-ONNX while making recording
        // treat transcription as an always-present product capability.
        single<TranscriptionService> {
            InstallTimeTranscriptionService(
                context = androidContext(),
                scope = get(),
                providerLoader = get(),
                modelLoadDispatcher = get(),
            )
        }

        // Speech in a video is transcribed from the video file itself, on this device.
        single {
            val mediaFiles = get<MediaFileResolver>()
            VideoCaptions(
                hasSound = { uri -> videoHasSound(androidContext(), mediaFiles.playableUri(uri)) },
                // Loading the recognizer reads the speech feature from disk, so it waits for the first caption
                // and stays off the main thread.
                transcribe = { uri ->
                    withContext(Dispatchers.IO) {
                        get<TranscriptionService>().transcribeAudioFile(mediaFiles.filePath(uri) ?: uri)
                    }
                },
            )
        }

        // CED remains an optional model download inside the installed speech feature.
        single<AudioTaggingService> {
            InstallTimeAudioTaggingService(
                context = androidContext(),
                providerLoader = get(),
                modelLoadDispatcher = get(),
            )
        }
    }

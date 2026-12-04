package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.SpeechMetadata
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "VoicePipeline"
private const val TTS_SAMPLE_RATE = 24000
private const val CAPTURE_SAMPLE_RATE = 16000

class VoicePipeline(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    @Volatile
    private var currentLocaleTag = "bn-BD"
    private var recognitionLocaleOverride: String? = null
    @Volatile
    private var currentVoiceName = "Charon"
    @Volatile
    private var currentSpeechRate = 1.0f
    @Volatile
    private var customAssistantName = ""

    private val ttsModelsByKey = mutableMapOf<String, GenerativeModel>()
    @Volatile
    private var preferredNeuralTtsOptionIdx = 0
    @Volatile
    private var neuralTtsCooldownUntilMs = 0L
    @Volatile
    private var consecutiveNeuralTtsFailures = 0
    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    private var activeSpeakJob: Job? = null
    private var activeCueJob: Job? = null
    private var activeCaptureJob: Job? = null
    private var activeVadWakeJob: Job? = null
    private val activeWakeChecks = AtomicInteger(0)
    private val micMutex = Mutex()
    @Volatile
    private var speakGeneration = 0L

    @Volatile
    private var stopCaptureRequested = false
    @Volatile
    private var stopSpeakRequested = false
    @Volatile
    private var hasOfflineBengaliTts = true

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isWakeWordListening = MutableStateFlow(false)
    val isWakeWordListening: StateFlow<Boolean> = _isWakeWordListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _ttsAvailable = MutableStateFlow(true)
    val ttsAvailable: StateFlow<Boolean> = _ttsAvailable.asStateFlow()

    private val _isBengaliVoiceReady = MutableStateFlow(true)
    val isBengaliVoiceReady: StateFlow<Boolean> = _isBengaliVoiceReady.asStateFlow()

    private var onFinalSpeechResult: ((String) -> Unit)? = null
    private var onFinalAudioResult: ((ByteArray) -> Unit)? = null
    private var onSpeechError: ((String) -> Unit)? = null
    private var onSilentTimeoutCallback: (() -> Unit)? = null
    private var onWakeWordDetectedCallback: ((String?) -> Unit)? = null
    private var onWakeAudioBurstCallback: (suspend (ByteArray) -> Pair<Boolean, String?>)? = null
    private var pendingUtteranceCallback: (() -> Unit)? = null

    private var wakeModeActive = false
    private var isContinuousCaptureSession = false
    private var recognizerSessionActive = false
    private var wakeTriggeredThisSession = false
    private var consecutiveSrFailures = 0
    private var useVadWakeFallback = false
    private var peakRmsInSession = 0f

    private var wakeRestartRunnable: Runnable? = null
    private var partialWakeRunnable: Runnable? = null
    private var systemTtsWatchdogRunnable: Runnable? = null
    @Volatile
    private var finalSystemUtteranceId: String? = null
    private var systemTtsChunks: List<String> = emptyList()
    private var systemTtsBaseUtteranceId: String = ""
    private var systemTtsNextQueueIndex: Int = 0
    private var systemTtsSessionId: Long = 0L
    private val systemTtsChunkLengths = mutableMapOf<String, Int>()

    private val activationChimePcm: ByteArray by lazy { synthesizeActivationChimePcm() }
    private val listeningCuePcm: ByteArray by lazy { synthesizeListeningCuePcm() }
    private val listeningEndedCuePcm: ByteArray by lazy { synthesizeListeningEndedCuePcm() }
    private val speakingCuePcm: ByteArray by lazy { synthesizeSpeakingCuePcm() }
    private val speakingFinishedCuePcm: ByteArray by lazy { synthesizeSpeakingFinishedCuePcm() }

    init {
        initSystemTextToSpeech()
    }

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateTtsModel(
        modelName: String,
        voiceName: String,
        localeTag: String?
    ): GenerativeModel {
        val ttsLocale = localeTag?.let { if (it.startsWith("bn")) "bn-BD" else "en-US" }
        val cacheKey = "$modelName|$voiceName|${ttsLocale ?: "auto"}"
        return synchronized(ttsModelsByKey) {
            ttsModelsByKey.getOrPut(cacheKey) {
                Firebase.ai.generativeModel(
                    modelName = modelName,
                    generationConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.AUDIO)
                        speechConfig = if (ttsLocale != null) {
                            SpeechConfig(
                                voice = Voice(voiceName),
                                languageCode = ttsLocale
                            )
                        } else {
                            SpeechConfig(
                                voice = Voice(voiceName)
                            )
                        }
                    }
                )
            }
        }
    }

    private fun initSystemTextToSpeech() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                applySystemTtsLocale(currentLocaleTag)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            if (!stopSpeakRequested && isCurrentSystemUtterance(utteranceId)) {
                                _isSpeaking.value = true
                                val len = utteranceId?.let { systemTtsChunkLengths[it] } ?: 240
                                scheduleSystemTtsWatchdog(computeWatchdogTimeoutMs(len))
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            handleSystemUtteranceCompleted(utteranceId)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            handleSystemUtteranceError(utteranceId)
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post {
                            handleSystemUtteranceError(utteranceId)
                        }
                    }
                })
                _ttsAvailable.value = true
            } else {
                Log.w(TAG, "System TextToSpeech init status=$status; Gemini Neural Voice remains active.")
            }
        }
    }

    private fun isCurrentSystemUtterance(utteranceId: String?): Boolean {
        if (utteranceId == null) return false
        return systemTtsBaseUtteranceId.isNotBlank() && utteranceId.startsWith(systemTtsBaseUtteranceId)
    }

    private fun computeWatchdogTimeoutMs(chunkCharLength: Int): Long {
        val speed = currentSpeechRate.coerceIn(0.8f, 1.3f)
        val estimatedMs = ((chunkCharLength.coerceAtLeast(50) * 260L) / speed).toLong() + 22_000L
        return maxOf(45_000L, estimatedMs)
    }

    private fun handleSystemUtteranceCompleted(utteranceId: String?) {
        if (stopSpeakRequested || !isCurrentSystemUtterance(utteranceId)) return
        val isFinalChunk = utteranceId == finalSystemUtteranceId
        if (!isFinalChunk) {
            enqueueNextSystemTtsChunk()
            val nextLen = systemTtsChunkLengths.values.maxOrNull() ?: 240
            scheduleSystemTtsWatchdog(computeWatchdogTimeoutMs(nextLen))
            return
        }
        finishSystemTtsPlayback()
    }

    private fun handleSystemUtteranceError(utteranceId: String?) {
        if (stopSpeakRequested) return
        if (utteranceId != null && !isCurrentSystemUtterance(utteranceId)) return
        val isFinalChunk = utteranceId == null || finalSystemUtteranceId == null || utteranceId == finalSystemUtteranceId
        if (!isFinalChunk && systemTtsNextQueueIndex < systemTtsChunks.size) {
            Log.w(TAG, "System TTS chunk error ($utteranceId); continuing to next chunk.")
            enqueueNextSystemTtsChunk()
            scheduleSystemTtsWatchdog(40_000L)
            return
        }
        finishSystemTtsPlayback()
    }

    private fun finishSystemTtsPlayback() {
        cancelSystemTtsWatchdog()
        val hadChunks = systemTtsChunks.isNotEmpty()
        finalSystemUtteranceId = null
        systemTtsChunks = emptyList()
        systemTtsNextQueueIndex = 0
        systemTtsChunkLengths.clear()
        val shouldPlayEndCue = hadChunks && !stopSpeakRequested
        if (shouldPlayEndCue) {
            val prevCue = activeCueJob
            activeCueJob = audioScope.launch {
                runCatching { prevCue?.cancelAndJoin() }
                if (isActive && !stopSpeakRequested) {
                    runCatching { playPcmBuffer(speakingFinishedCuePcm, TTS_SAMPLE_RATE) }
                }
                mainHandler.post {
                    _isSpeaking.value = false
                    val callback = pendingUtteranceCallback
                    pendingUtteranceCallback = null
                    if (!stopSpeakRequested) {
                        callback?.invoke()
                    }
                }
            }
            return
        }
        _isSpeaking.value = false
        val callback = pendingUtteranceCallback
        pendingUtteranceCallback = null
        if (!stopSpeakRequested) {
            callback?.invoke()
        }
    }

    fun setLocale(localeTag: String) {
        if (currentLocaleTag != localeTag) {
            currentLocaleTag = localeTag
            recognitionLocaleOverride = null
        }
        if (ttsReady) {
            applySystemTtsLocale(localeTag)
        }
    }

    fun setVoiceName(voiceName: String) {
        if (voiceName.isNotBlank()) {
            currentVoiceName = voiceName
            if (ttsReady) {
                applySystemTtsLocale(currentLocaleTag)
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.8f, 1.3f)
        currentSpeechRate = clamped
        if (ttsReady) {
            tts?.setSpeechRate(clamped)
        }
    }

    fun setAssistantName(name: String) {
        customAssistantName = name.trim()
    }

    private fun applySystemTtsLocale(localeTag: String) {
        val engine = tts ?: return
        val wantFemale = isFemaleVoice(currentVoiceName)
        val isBn = localeTag.startsWith("bn")
        val bestVoice = runCatching {
            val preferredCountry = if (isBn) "BD" else "US"
            engine.voices
                ?.filter { voice ->
                    val lang = voice.locale.language.lowercase(Locale.ROOT)
                    val matchesLang = if (isBn) {
                        lang == "bn" || lang == "ben"
                    } else {
                        lang == "en"
                    }
                    matchesLang &&
                        !voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                }
                ?.sortedWith(
                    compareByDescending<android.speech.tts.Voice> { voiceMatchesGender(it, wantFemale) }
                        .thenByDescending { !voiceMatchesGender(it, !wantFemale) }
                        .thenByDescending { !it.isNetworkConnectionRequired }
                        .thenByDescending { it.quality >= android.speech.tts.Voice.QUALITY_HIGH }
                        .thenByDescending { it.locale.country.equals(preferredCountry, ignoreCase = true) }
                        .thenByDescending { it.quality }
                )
                ?.firstOrNull()
        }.getOrNull()

        var assignedGenderMatch = false
        if (isBn) {
            val bdLocale = Locale.Builder().setLanguage("bn").setRegion("BD").build()
            val inLocale = Locale.Builder().setLanguage("bn").setRegion("IN").build()
            val bdResult = engine.setLanguage(bdLocale)
            val hasBd = bdResult != TextToSpeech.LANG_MISSING_DATA && bdResult != TextToSpeech.LANG_NOT_SUPPORTED
            val hasIn = if (!hasBd) {
                val inResult = engine.setLanguage(inLocale)
                inResult != TextToSpeech.LANG_MISSING_DATA && inResult != TextToSpeech.LANG_NOT_SUPPORTED
            } else false

            hasOfflineBengaliTts = hasBd || hasIn || bestVoice != null
            _isBengaliVoiceReady.value = hasOfflineBengaliTts || isNetworkAvailable()
            if (!hasOfflineBengaliTts) {
                engine.setLanguage(Locale.US)
            } else if (bestVoice != null) {
                // Set locale to match the chosen voice first so bn-IN/Samsung female voices aren't overridden by bn-BD defaults
                engine.setLanguage(bestVoice.locale)
                val setRes = runCatching { engine.setVoice(bestVoice) }.getOrDefault(TextToSpeech.ERROR)
                if (setRes == TextToSpeech.SUCCESS) {
                    assignedGenderMatch = voiceMatchesGender(bestVoice, wantFemale)
                }
            }
        } else {
            hasOfflineBengaliTts = true
            engine.setLanguage(Locale.US)
            if (bestVoice != null) {
                engine.setLanguage(bestVoice.locale)
                val setRes = runCatching { engine.setVoice(bestVoice) }.getOrDefault(TextToSpeech.ERROR)
                if (setRes == TextToSpeech.SUCCESS) {
                    assignedGenderMatch = voiceMatchesGender(bestVoice, wantFemale)
                }
            }
            _isBengaliVoiceReady.value = true
        }

        // Preserve natural human formants when exact gender voice pack is present;
        // if offline device only has an opposite-gender/neutral voice pack, apply distinct feminine pitch lift.
        val pitch = when {
            assignedGenderMatch && wantFemale -> 1.05f
            assignedGenderMatch && !wantFemale -> 0.96f
            wantFemale -> 1.48f
            else -> 0.85f
        }
        engine.setPitch(pitch)
        val rateBoost = if (wantFemale && !assignedGenderMatch) 1.04f else 1.0f
        engine.setSpeechRate((currentSpeechRate * rateBoost).coerceIn(0.8f, 1.35f))
    }

    private fun voiceMatchesGender(voice: android.speech.tts.Voice, wantFemale: Boolean): Boolean {
        return matchesVoiceGenderCode(voice.name, voice.features, wantFemale)
    }

    private fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Direct Tap-to-Speak / Follow-Up Mic capture.
     * Prefers direct AudioRecord + VAD -> Gemini multimodal audio when online (accurate Bengali,
     * Banglish, English regardless of Google SpeechRecognizer availability), with SpeechRecognizer fallback.
     */
    fun startListening(
        localeTag: String,
        continuousSession: Boolean = false,
        onTextResult: (String) -> Unit,
        onAudioResult: (ByteArray) -> Unit,
        onSilentTimeout: (() -> Unit)? = null,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            if (!hasRecordPermission()) {
                onError(
                    if (localeTag.startsWith("bn")) "মাইক্রোফোন অনুমতি প্রয়োজন।"
                    else "Microphone permission required."
                )
                return@post
            }

            stopAllListeningInternal()
            stopSpeakingInternal()

            if (currentLocaleTag != localeTag) {
                currentLocaleTag = localeTag
                recognitionLocaleOverride = null
            }
            isContinuousCaptureSession = continuousSession
            onFinalSpeechResult = onTextResult
            onFinalAudioResult = onAudioResult
            onSilentTimeoutCallback = onSilentTimeout
            onSpeechError = onError
            onWakeWordDetectedCallback = null
            _partialTranscript.value = ""
            _rmsLevel.value = 0f

            if (isNetworkAvailable()) {
                startDirectAudioCapture(localeTag, continuousSession)
            } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
                stopCaptureRequested = false
                _isListening.value = true
                val prevCapture = activeCaptureJob
                activeCaptureJob = audioScope.launch {
                    runCatching { prevCapture?.cancelAndJoin() }
                    if (!isActive || stopCaptureRequested) return@launch
                    runCatching { playPcmBuffer(listeningCuePcm, TTS_SAMPLE_RATE) }
                    delay(35L)
                    mainHandler.post {
                        if (!stopCaptureRequested) {
                            recreateAndStartRecognizer(recognitionLocaleOverride ?: localeTag)
                        }
                    }
                }
            } else {
                onError(
                    if (localeTag.startsWith("bn")) {
                        "ইন্টারনেট বা অফলাইন ভয়েস সেবা পাওয়া যায়নি। নিচে লিখে জিজ্ঞেস করুন।"
                    } else {
                        "Internet or offline speech recognition unavailable. Please type below."
                    }
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startDirectAudioCapture(localeTag: String, continuousSession: Boolean) {
        stopCaptureRequested = false
        _isListening.value = true
        val prevWake = activeVadWakeJob
        val prevCapture = activeCaptureJob
        activeCaptureJob = audioScope.launch {
            runCatching { prevWake?.cancelAndJoin() }
            runCatching { prevCapture?.cancelAndJoin() }

            if (!isActive || stopCaptureRequested) {
                mainHandler.post { _isListening.value = false }
                return@launch
            }

            val prevCue = activeCueJob
            // Distinct rising cue so user hears by ear that Jarvis switched to Listening mode
            runCatching { prevCue?.cancelAndJoin() }
            runCatching { playPcmBuffer(listeningCuePcm, TTS_SAMPLE_RATE) }
            delay(35L)
            if (!isActive || stopCaptureRequested) {
                mainHandler.post { _isListening.value = false }
                return@launch
            }

            val rawPcm: ByteArray
            var capturedSpeech = false
            var hardwareFailed = false

            micMutex.withLock {
                val recorder = createAudioRecord()
                if (recorder == null) {
                    hardwareFailed = true
                    rawPcm = ByteArray(0)
                } else {
                    val agc = attachAutomaticGainControl(recorder.audioSessionId)
                    val ns = attachNoiseSuppressor(recorder.audioSessionId)

                    val pcmOut = ByteArrayOutputStream()
                    val frameShorts = ShortArray(320) // 20ms @ 16kHz
                    val frameBytes = ByteArray(frameShorts.size * 2)
                    val preRollMaxBytes = 19200 // 600ms pre-roll so soft leading syllables are never clipped
                    var speechStarted = false
                    var speechMs = 0
                    var onsetConsecutiveFrames = 0
                    var trailingSilenceMs = 0
                    var elapsedMs = 0
                    var noiseFloor = 65.0
                    var consecutiveZeroReads = 0
                    var anyValidRead = false

                    val noSpeechTimeoutMs = if (continuousSession) 11_000 else 6_000

                    try {
                        recorder.startRecording()
                        if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                            hardwareFailed = true
                        }
                        while (isActive && !stopCaptureRequested && !hardwareFailed) {
                            val read = recorder.read(frameShorts, 0, frameShorts.size)
                            if (read <= 0) {
                                consecutiveZeroReads++
                                if (!anyValidRead && consecutiveZeroReads >= 12) {
                                    Log.w(TAG, "AudioRecord yielded no audio frames ($read); switching to SpeechRecognizer.")
                                    hardwareFailed = true
                                    break
                                }
                                delay(15L)
                                continue
                            }
                            consecutiveZeroReads = 0
                            anyValidRead = true

                            val rms = computeRms(frameShorts, read)
                            val norm = ((rms - noiseFloor * 0.85) / 1400.0).toFloat().coerceIn(0f, 1f)
                            _rmsLevel.value = norm

                            // Calibrate ambient noise floor accurately from quiet room baseline up to noisy streets
                            if (!speechStarted && elapsedMs < 200) {
                                noiseFloor = ((noiseFloor * 0.65) + (rms * 0.35)).coerceIn(22.0, 900.0)
                            } else if (!speechStarted) {
                                val alpha = if (rms < noiseFloor) 0.14 else 0.03
                                noiseFloor = ((noiseFloor * (1.0 - alpha)) + (rms * alpha)).coerceIn(22.0, 900.0)
                            }

                            val startThreshold = max(noiseFloor * 1.45, 65.0)
                            val sustainThreshold = max(noiseFloor * 1.24, 48.0)

                            ByteBuffer.wrap(frameBytes, 0, read * 2)
                                .order(ByteOrder.LITTLE_ENDIAN)
                                .asShortBuffer()
                                .put(frameShorts, 0, read)

                            if (!speechStarted) {
                                if (pcmOut.size() > preRollMaxBytes) {
                                    val recent = pcmOut.toByteArray()
                                    pcmOut.reset()
                                    val keep = preRollMaxBytes / 2
                                    pcmOut.write(recent, recent.size - keep, keep)
                                }
                                pcmOut.write(frameBytes, 0, read * 2)

                                if (rms >= startThreshold) {
                                    onsetConsecutiveFrames++
                                    if (onsetConsecutiveFrames >= 2 || rms >= startThreshold * 1.35) {
                                        speechStarted = true
                                        speechMs = onsetConsecutiveFrames * 20
                                        trailingSilenceMs = 0
                                    }
                                } else {
                                    onsetConsecutiveFrames = 0
                                }

                                if (!speechStarted && elapsedMs >= noSpeechTimeoutMs) {
                                    break
                                }
                            } else {
                                pcmOut.write(frameBytes, 0, read * 2)
                                if (rms >= sustainThreshold) {
                                    speechMs += 20
                                    trailingSilenceMs = 0
                                } else {
                                    trailingSilenceMs += 20
                                    if (trailingSilenceMs >= 600 && speechMs >= 140) {
                                        break
                                    }
                                }
                                if (elapsedMs >= noSpeechTimeoutMs + 14_000) break
                            }
                            elapsedMs += 20
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "AudioRecord capture error", e)
                        hardwareFailed = !anyValidRead
                    } finally {
                        runCatching { agc?.release() }
                        runCatching { ns?.release() }
                        runCatching { recorder.stop() }
                        runCatching { recorder.release() }
                        _rmsLevel.value = 0f
                    }

                    rawPcm = pcmOut.toByteArray()
                    capturedSpeech = speechStarted && speechMs >= 120 && rawPcm.size > 2400
                }
            }

            if (hardwareFailed && !stopCaptureRequested) {
                mainHandler.post {
                    _isListening.value = false
                    if (SpeechRecognizer.isRecognitionAvailable(context)) {
                        recreateAndStartRecognizer(recognitionLocaleOverride ?: localeTag)
                    } else {
                        onSpeechError?.invoke(
                            if (localeTag.startsWith("bn")) "মাইক্রোফোন চালু করা যায়নি।"
                            else "Could not open microphone."
                        )
                    }
                }
                return@launch
            }

            if (capturedSpeech) {
                // Play crisp closing cue concurrently while dispatching audio so user hears listening ended with 0ms delay
                playTransitionCueNonBlocking(listeningEndedCuePcm)
            }

            if (capturedSpeech) {
                // Play crisp closing cue concurrently while dispatching audio so user hears listening ended with 0ms delay
                playTransitionCueNonBlocking(listeningEndedCuePcm)
            }

            mainHandler.post {
                _isListening.value = false
                if (capturedSpeech) {
                    val boostedPcm = normalizePcmForSoftSpeech(rawPcm)
                    val wav = wrapPcmAsWav(boostedPcm, CAPTURE_SAMPLE_RATE)
                    onFinalAudioResult?.invoke(wav)
                } else if (!stopCaptureRequested) {
                    val silentCb = onSilentTimeoutCallback
                    if (continuousSession && silentCb != null) {
                        silentCb.invoke()
                    } else {
                        onSpeechError?.invoke(
                            if (localeTag.startsWith("bn")) "কোনো কথা শোনা যায়নি, আবার বলুন বা নিচে লিখুন।"
                            else "No speech detected. Please try again or type below."
                        )
                    }
                } else {
                    onSpeechError?.invoke("")
                }
            }
        }
    }

    /**
     * Starts continuous Wake-Word listening ("জার্ভিস" / "Jarvis"), both in foreground and locked screen.
     * Prefers ultra-sensitive calibrated AudioRecord VAD + software gain boost when online so whispers
     * and soft speech trigger reliably without Android SpeechRecognizer timeout beeps.
     */
    fun startWakeWordListening(
        localeTag: String,
        onWakeWordDetected: (String?) -> Unit,
        onWakeAudioBurst: suspend (ByteArray) -> Pair<Boolean, String?>,
        onFatalError: (String) -> Unit
    ) {
        mainHandler.post {
            if (!hasRecordPermission()) {
                onFatalError(
                    if (localeTag.startsWith("bn")) "মাইক্রোফোন অনুমতি প্রয়োজন।"
                    else "Microphone permission required."
                )
                return@post
            }
            if (_isListening.value || _isSpeaking.value) return@post

            // Prevent double-starting if already actively listening in wake mode
            if (wakeModeActive && (recognizerSessionActive || activeVadWakeJob?.isActive == true)) {
                onWakeWordDetectedCallback = onWakeWordDetected
                onWakeAudioBurstCallback = onWakeAudioBurst
                onSpeechError = onFatalError
                return@post
            }

            cancelWakeTimers()
            wakeModeActive = true
            wakeTriggeredThisSession = false
            _isWakeWordListening.value = true
            if (currentLocaleTag != localeTag) {
                currentLocaleTag = localeTag
                recognitionLocaleOverride = null
            }
            onWakeWordDetectedCallback = onWakeWordDetected
            onWakeAudioBurstCallback = onWakeAudioBurst
            onSpeechError = onFatalError
            onFinalSpeechResult = null
            onFinalAudioResult = null
            _partialTranscript.value = ""

            if (useVadWakeFallback || isNetworkAvailable() || !SpeechRecognizer.isRecognitionAvailable(context)) {
                startVadWakeMonitor()
            } else if (speechRecognizer == null) {
                recreateAndStartRecognizer(recognitionLocaleOverride ?: localeTag)
            } else if (!recognizerSessionActive) {
                startRecognizerSession(recognitionLocaleOverride ?: localeTag)
            }
        }
    }

    fun pauseWakeWordListening() {
        mainHandler.post {
            cancelWakeTimers()
            wakeModeActive = false
            wakeTriggeredThisSession = false
            _isWakeWordListening.value = false
            activeVadWakeJob?.cancel()
            destroyRecognizer()
            _rmsLevel.value = 0f
        }
    }

    private fun stopAllListeningInternal() {
        cancelWakeTimers()
        wakeModeActive = false
        wakeTriggeredThisSession = false
        _isWakeWordListening.value = false
        activeVadWakeJob?.cancel()
        stopCaptureRequested = true
        activeCaptureJob?.cancel()
        destroyRecognizer()
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    @SuppressLint("MissingPermission")
    private fun startVadWakeMonitor() {
        destroyRecognizer()
        val prevWake = activeVadWakeJob
        val prevCapture = activeCaptureJob
        activeVadWakeJob = audioScope.launch {
            runCatching { prevWake?.cancelAndJoin() }
            runCatching { prevCapture?.cancelAndJoin() }
            if (!isActive || !wakeModeActive || _isSpeaking.value || _isListening.value) return@launch

            if (!isNetworkAvailable() && SpeechRecognizer.isRecognitionAvailable(context)) {
                mainHandler.post {
                    if (wakeModeActive && !_isSpeaking.value && !_isListening.value) {
                        recreateAndStartRecognizer(recognitionLocaleOverride ?: currentLocaleTag)
                    }
                }
                return@launch
            }

            micMutex.withLock {
                val recorder = createAudioRecord() ?: run {
                    Log.w(TAG, "VAD wake AudioRecord unavailable")
                    mainHandler.post {
                        if (wakeModeActive && SpeechRecognizer.isRecognitionAvailable(context)) {
                            recreateAndStartRecognizer(recognitionLocaleOverride ?: currentLocaleTag)
                        } else {
                            _isWakeWordListening.value = false
                            wakeModeActive = false
                        }
                    }
                    return@withLock
                }

                val agc = attachAutomaticGainControl(recorder.audioSessionId)
                val ns = attachNoiseSuppressor(recorder.audioSessionId)

                val frameShorts = ShortArray(320) // 20ms @ 16kHz
                val frameBytes = ByteArray(frameShorts.size * 2)
                val preRollMaxBytes = 16000 // 500ms pre-roll
                val preRoll = ByteArrayOutputStream()
                val speechBuf = ByteArrayOutputStream()
                var noiseFloor = 65.0
                var elapsedMs = 0
                var onsetConsecutiveFrames = 0
                var speaking = false
                var speechMs = 0
                var silenceMs = 0
                var peakSpeechRms = 0.0
                var consecutiveZeroReads = 0
                var anyValidRead = false

                try {
                    recorder.startRecording()
                    if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        throw IllegalStateException("AudioRecord failed to enter RECORDSTATE_RECORDING")
                    }
                    while (isActive && wakeModeActive && !_isSpeaking.value && !_isListening.value) {
                        val read = recorder.read(frameShorts, 0, frameShorts.size)
                        if (read <= 0) {
                            consecutiveZeroReads++
                            if (!anyValidRead && consecutiveZeroReads >= 15) {
                                Log.w(TAG, "VAD wake AudioRecord read=$read; falling back to SpeechRecognizer.")
                                mainHandler.post {
                                    if (wakeModeActive && SpeechRecognizer.isRecognitionAvailable(context)) {
                                        useVadWakeFallback = false
                                        recreateAndStartRecognizer(recognitionLocaleOverride ?: currentLocaleTag)
                                    }
                                }
                                break
                            }
                            delay(20L)
                            continue
                        }
                        consecutiveZeroReads = 0
                        anyValidRead = true

                        val rms = computeRms(frameShorts, read)
                        _rmsLevel.value = ((rms - noiseFloor * 0.85) / 1400.0).toFloat().coerceIn(0f, 0.7f)

                        ByteBuffer.wrap(frameBytes, 0, read * 2)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .asShortBuffer()
                            .put(frameShorts, 0, read)

                        if (!speaking) {
                            if (elapsedMs < 180) {
                                noiseFloor = ((noiseFloor * 0.65) + (rms * 0.35)).coerceIn(20.0, 850.0)
                            } else {
                                val alpha = if (rms < noiseFloor) 0.14 else 0.03
                                noiseFloor = ((noiseFloor * (1.0 - alpha)) + (rms * alpha)).coerceIn(20.0, 850.0)
                            }
                            val startThreshold = max(noiseFloor * 1.60, 75.0)

                            if (preRoll.size() > preRollMaxBytes) {
                                val prev = preRoll.toByteArray()
                                preRoll.reset()
                                val keep = preRollMaxBytes / 2
                                preRoll.write(prev, prev.size - keep, keep)
                            }
                            preRoll.write(frameBytes, 0, read * 2)

                            if (rms >= startThreshold) {
                                onsetConsecutiveFrames++
                                if (rms > peakSpeechRms) peakSpeechRms = rms
                                if (onsetConsecutiveFrames >= 2 || rms >= startThreshold * 1.40) {
                                    speaking = true
                                    speechMs = onsetConsecutiveFrames * 20
                                    silenceMs = 0
                                    speechBuf.reset()
                                    speechBuf.write(preRoll.toByteArray())
                                }
                            } else {
                                onsetConsecutiveFrames = 0
                                peakSpeechRms = 0.0
                            }
                        } else {
                            speechBuf.write(frameBytes, 0, read * 2)
                            if (rms > peakSpeechRms) peakSpeechRms = rms
                            val sustainThreshold = max(noiseFloor * 1.25, 52.0)
                            if (rms >= sustainThreshold) {
                                speechMs += 20
                                silenceMs = 0
                            } else {
                                silenceMs += 20
                            }

                            if ((silenceMs >= 360 && speechMs >= 160) || speechBuf.size() >= 76_800) {
                                val rawPcm = speechBuf.toByteArray()
                                val hasClearEnergy = peakSpeechRms >= max(noiseFloor * 1.75, 88.0)
                                if (speechMs >= 160 && rawPcm.size >= 4800 && hasClearEnergy) {
                                    val boosted = normalizePcmForSoftSpeech(rawPcm)
                                    val wav = wrapPcmAsWav(boosted, CAPTURE_SAMPLE_RATE)
                                    dispatchWakeBurstCheckAsync(wav)
                                }
                                speaking = false
                                onsetConsecutiveFrames = 0
                                speechMs = 0
                                silenceMs = 0
                                peakSpeechRms = 0.0
                                preRoll.reset()
                                val tailKeep = min(rawPcm.size, 6400)
                                if (tailKeep > 0) {
                                    preRoll.write(rawPcm, rawPcm.size - tailKeep, tailKeep)
                                }
                                speechBuf.reset()
                            }
                        }
                        elapsedMs += 20
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "VAD wake capture error", e)
                } finally {
                    runCatching { agc?.release() }
                    runCatching { ns?.release() }
                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                    _rmsLevel.value = 0f
                }
            }
        }
    }

    private fun dispatchWakeBurstCheckAsync(wav: ByteArray) {
        if (!wakeModeActive || wakeTriggeredThisSession || _isSpeaking.value || _isListening.value) return
        if (!isNetworkAvailable()) {
            mainHandler.post {
                if (wakeModeActive && !_isSpeaking.value && !_isListening.value && SpeechRecognizer.isRecognitionAvailable(context)) {
                    activeVadWakeJob?.cancel()
                    recreateAndStartRecognizer(recognitionLocaleOverride ?: currentLocaleTag)
                }
            }
            return
        }
        val checker = onWakeAudioBurstCallback ?: return
        if (activeWakeChecks.get() >= 2) return

        activeWakeChecks.incrementAndGet()
        audioScope.launch {
            try {
                if (!wakeModeActive || wakeTriggeredThisSession || _isSpeaking.value || _isListening.value) return@launch
                val (isWake, remainder) = checker(wav)
                if (isWake && wakeModeActive && !wakeTriggeredThisSession) {
                    mainHandler.post {
                        if (wakeModeActive && !wakeTriggeredThisSession && !_isSpeaking.value && !_isListening.value) {
                            triggerWakeWord(remainder)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Async wake burst verification error", e)
            } finally {
                activeWakeChecks.decrementAndGet()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(): AudioRecord? {
        if (!hasRecordPermission()) return null
        val minBuf = AudioRecord.getMinBufferSize(
            CAPTURE_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val sources = listOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.DEFAULT
        )
        for (src in sources) {
            val ar = runCatching {
                AudioRecord(
                    src,
                    CAPTURE_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull()
            if (ar != null && ar.state == AudioRecord.STATE_INITIALIZED) {
                return ar
            }
            runCatching { ar?.release() }
        }
        return null
    }

    private fun attachAutomaticGainControl(audioSessionId: Int): AutomaticGainControl? {
        return runCatching {
            if (AutomaticGainControl.isAvailable()) {
                AutomaticGainControl.create(audioSessionId)?.apply { enabled = true }
            } else null
        }.getOrNull()
    }

    private fun attachNoiseSuppressor(audioSessionId: Int): NoiseSuppressor? {
        return runCatching {
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(audioSessionId)?.apply { enabled = true }
            } else null
        }.getOrNull()
    }

    private fun computeRms(samples: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        return sqrt(sumSq / count)
    }

    private fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val totalDataLen = pcm.size + 36
        val byteRate = sampleRate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(1.toShort()) // Mono
            putInt(sampleRate)
            putInt(byteRate)
            putShort(2.toShort()) // Block align
            putShort(16.toShort()) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size)
        }.array()
        return header + pcm
    }

    private fun recreateAndStartRecognizer(localeTag: String) {
        destroyRecognizer()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(createRecognitionListener())
        }
        startRecognizerSession(localeTag)
    }

    private fun destroyRecognizer() {
        recognizerSessionActive = false
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun startRecognizerSession(localeTag: String) {
        val recognizer = speechRecognizer ?: run {
            recreateAndStartRecognizer(localeTag)
            return
        }
        if (recognizerSessionActive) return

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        wakeTriggeredThisSession = false
        peakRmsInSession = 0f
        recognizerSessionActive = true
        runCatching {
            if (!wakeModeActive) {
                _isListening.value = true
            }
            recognizer.startListening(intent)
        }.onFailure { e ->
            Log.e(TAG, "Failed to start listening", e)
            recognizerSessionActive = false
            _isListening.value = false
            _isWakeWordListening.value = false
            wakeModeActive = false
            onSpeechError?.invoke(e.localizedMessage ?: "Microphone failed to start.")
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (activeCaptureJob?.isActive == true) {
                stopCaptureRequested = true
                return@post
            }
            cancelWakeTimers()
            wakeModeActive = false
            wakeTriggeredThisSession = false
            recognizerSessionActive = false
            _isWakeWordListening.value = false
            runCatching { speechRecognizer?.stopListening() }
            _isListening.value = false
            _rmsLevel.value = 0f
            onSpeechError?.invoke("")
        }
    }

    fun playActivationChime(onDone: () -> Unit) {
        mainHandler.post {
            stopAllListeningInternal()
            stopSpeakingInternal()
            stopSpeakRequested = false
            _isSpeaking.value = true

            activeSpeakJob = audioScope.launch {
                var completedNormally = false
                try {
                    playPcmBuffer(activationChimePcm, TTS_SAMPLE_RATE)
                    if (isActive && !stopSpeakRequested) {
                        completedNormally = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Activation chime skipped", e)
                    if (isActive && !stopSpeakRequested) {
                        completedNormally = true
                    }
                } finally {
                    mainHandler.post {
                        _isSpeaking.value = false
                        if (completedNormally && !stopSpeakRequested) {
                            onDone()
                        }
                    }
                }
            }
        }
    }

    fun speak(
        text: String,
        utteranceId: String = "jarvis_${System.currentTimeMillis()}",
        onFinished: (() -> Unit)? = null
    ) {
        mainHandler.post {
            if (text.isBlank()) {
                onFinished?.invoke()
                return@post
            }

            stopAllListeningInternal()
            stopSpeakingInternal()
            stopSpeakRequested = false
            pendingUtteranceCallback = onFinished
            _isSpeaking.value = true

            val useNeuralTts = isNetworkAvailable() &&
                (System.currentTimeMillis() >= neuralTtsCooldownUntilMs || !ttsReady)
            if (useNeuralTts) {
                speakWithGeminiNeuralTts(text, utteranceId)
            } else {
                speakWithSystemTts(text, utteranceId, playCue = true)
            }
        }
    }

    private fun speakWithGeminiNeuralTts(text: String, utteranceId: String) {
        val voice = currentVoiceName
        val localeSnapshot = currentLocaleTag
        val spokenText = normalizeTextForSpeech(text, localeSnapshot)
        if (spokenText.isBlank()) {
            mainHandler.post {
                _isSpeaking.value = false
                val cb = pendingUtteranceCallback
                pendingUtteranceCallback = null
                if (!stopSpeakRequested) {
                    cb?.invoke()
                }
            }
            return
        }

        // Larger chunks reduce RPM rate-limit drops and keep long text playback uninterrupted.
        val chunks = splitSpeechChunks(spokenText, maxChunkChars = 1050)
        if (chunks.isEmpty()) {
            mainHandler.post {
                _isSpeaking.value = false
                val cb = pendingUtteranceCallback
                pendingUtteranceCallback = null
                if (!stopSpeakRequested) cb?.invoke()
            }
            return
        }

        val prevJob = activeSpeakJob
        val prevCue = activeCueJob
        val myGeneration = ++speakGeneration
        activeSpeakJob = audioScope.launch {
            runCatching { prevJob?.cancelAndJoin() }
            runCatching { prevCue?.join() }
            if (!isActive || stopSpeakRequested || speakGeneration != myGeneration) {
                return@launch
            }

            var track: AudioTrack? = null
            var totalFramesWritten = 0L
            var sampleRate = TTS_SAMPLE_RATE
            var receivedAnyAudio = false

            var spokeStartCueInTrack = false

            fun writePcmChunk(rawPcm: ByteArray, mimeType: String) {
                if (rawPcm.isEmpty() || stopSpeakRequested || speakGeneration != myGeneration) return
                val chunkRate = parseSampleRate(mimeType) ?: TTS_SAMPLE_RATE
                if (track != null && chunkRate != sampleRate) {
                    // Sample rate changed between fallback models: flush old track cleanly
                    releaseTrack(track)
                    if (activeAudioTrack === track) activeAudioTrack = null
                    track = null
                    totalFramesWritten = 0L
                    receivedAnyAudio = false
                }
                val pcm = if (!receivedAnyAudio) {
                    applySoftFadeIn(rawPcm)
                } else {
                    rawPcm
                }
                if (track == null) {
                    sampleRate = chunkRate
                    val newTrack = createStreamingAudioTrack(sampleRate)
                    val speed = currentSpeechRate.coerceIn(0.8f, 1.3f)
                    if (kotlin.math.abs(speed - 1.0f) > 0.04f) {
                        runCatching {
                            newTrack.playbackParams = newTrack.playbackParams.setSpeed(speed)
                        }
                    }
                    track = newTrack
                    activeAudioTrack = newTrack
                    newTrack.play()
                    // Play synchronized start-speaking cue right before the first spoken syllable arrives
                    if (!spokeStartCueInTrack && chunkRate == TTS_SAMPLE_RATE) {
                        spokeStartCueInTrack = true
                        var cueOff = 0
                        while (cueOff < speakingCuePcm.size && isActive && !stopSpeakRequested && speakGeneration == myGeneration) {
                            val w = newTrack.write(speakingCuePcm, cueOff, speakingCuePcm.size - cueOff, AudioTrack.WRITE_BLOCKING)
                            if (w <= 0) break
                            cueOff += w
                        }
                        totalFramesWritten += (cueOff / 2L)
                        val gapBytes = ByteArray(1920) // 40ms subtle pause between chime and first word
                        val gw = newTrack.write(gapBytes, 0, gapBytes.size, AudioTrack.WRITE_BLOCKING)
                        if (gw > 0) totalFramesWritten += (gw / 2L)
                    }
                }
                val currentTrack = track ?: return
                receivedAnyAudio = true
                consecutiveNeuralTtsFailures = 0
                neuralTtsCooldownUntilMs = 0L
                var offset = 0
                while (offset < pcm.size && isActive && !stopSpeakRequested && speakGeneration == myGeneration) {
                    val written = currentTrack.write(
                        pcm,
                        offset,
                        pcm.size - offset,
                        AudioTrack.WRITE_BLOCKING
                    )
                    if (written <= 0) break
                    offset += written
                }
                totalFramesWritten += (offset / 2L)
            }

            @OptIn(PublicPreviewAPI::class)
            suspend fun tryTtsChunkWithModel(
                chunkText: String,
                modelId: String,
                targetVoice: String,
                localeOverride: String?,
                useSpeechMetadata: Boolean
            ): Boolean {
                var chunkGotAudio = false
                val chunkTimeoutMs = minOf(18_000L, maxOf(10_000L, chunkText.length * 35L))
                return try {
                    val model = getOrCreateTtsModel(modelId, targetVoice, localeOverride)
                    val part = if (useSpeechMetadata) {
                        val stylePrompt = if (localeSnapshot.startsWith("bn")) {
                            "Warm, clear, natural human Bangladeshi Bengali voice with accurate pronunciation and smooth pacing"
                        } else {
                            "Warm, clear, natural human conversational voice with smooth pacing"
                        }
                        TextPart(chunkText, SpeechMetadata(style = stylePrompt))
                    } else {
                        TextPart(chunkText)
                    }
                    val payloadContent = Content(parts = listOf(part))

                    try {
                        withTimeout(chunkTimeoutMs) {
                            model.generateContentStream(payloadContent).collect { chunk ->
                                val parts = chunk.candidates.firstOrNull()?.content?.parts.orEmpty()
                                for (p in parts) {
                                    if (p is InlineDataPart && p.mimeType.startsWith("audio/")) {
                                        chunkGotAudio = true
                                        writePcmChunk(p.inlineData, p.mimeType)
                                    }
                                }
                            }
                        }
                    } catch (e: TimeoutCancellationException) {
                        if (!isActive || stopSpeakRequested || speakGeneration != myGeneration) throw e
                        Log.w(TAG, "Gemini TTS stream ($modelId, voice=$targetVoice, locale=$localeOverride) timed out after ${chunkTimeoutMs}ms")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Gemini TTS stream ($modelId, voice=$targetVoice, locale=$localeOverride) failed: ${e.message}")
                    }
                    chunkGotAudio
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Gemini TTS attempt ($modelId, voice=$targetVoice) failed: ${e.message}", e)
                    chunkGotAudio
                }
            }

            data class TtsConfigOption(
                val modelId: String,
                val voiceId: String,
                val localeOverride: String?,
                val useMetadata: Boolean
            )

            // Fast 2-option cascade avoids multi-minute stalls when Neural TTS hits transient timeouts or quotas
            val cascadeOptions = listOf(
                TtsConfigOption("gemini-3.1-flash-tts-preview", voice, null, false),
                TtsConfigOption("gemini-3.1-flash-tts-preview", voice, localeSnapshot, false)
            )
            var preferredIdx = preferredNeuralTtsOptionIdx.coerceIn(0, cascadeOptions.lastIndex)
            var failedAtChunkIndex = -1

            try {
                for ((idx, chunkText) in chunks.withIndex()) {
                    if (!isActive || stopSpeakRequested || speakGeneration != myGeneration) break
                    val primaryOpt = cascadeOptions[preferredIdx]
                    var ok = tryTtsChunkWithModel(
                        chunkText = chunkText,
                        modelId = primaryOpt.modelId,
                        targetVoice = primaryOpt.voiceId,
                        localeOverride = primaryOpt.localeOverride,
                        useSpeechMetadata = primaryOpt.useMetadata
                    )
                    if (!ok && idx == 0 && isActive && !stopSpeakRequested && speakGeneration == myGeneration) {
                        val altIdx = if (preferredIdx == 0) 1 else 0
                        val opt = cascadeOptions[altIdx]
                        ok = tryTtsChunkWithModel(chunkText, opt.modelId, opt.voiceId, opt.localeOverride, opt.useMetadata)
                        if (ok) {
                            preferredIdx = altIdx
                            preferredNeuralTtsOptionIdx = altIdx
                        }
                    }
                    if (!ok) {
                        failedAtChunkIndex = idx
                        break
                    }
                }

                val currentTrack = track
                if (stopSpeakRequested || !isActive || speakGeneration != myGeneration) {
                    releaseTrack(currentTrack)
                    if (activeAudioTrack === currentTrack) activeAudioTrack = null
                    return@launch
                }

                if (receivedAnyAudio && currentTrack != null) {
                    runCatching { currentTrack.stop() }
                    val speedFactor = currentSpeechRate.coerceIn(0.8f, 1.3f)
                    val initialHead = runCatching { currentTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL }
                        .getOrDefault(totalFramesWritten)
                    val remainingFrames = (totalFramesWritten - initialHead).coerceAtLeast(0L)
                    val remainingMs = ((remainingFrames * 1000L) / max(sampleRate, 8000) / speedFactor).toLong()
                    val waitDeadline = System.currentTimeMillis() + remainingMs + 1_200L
                    var lastHead = initialHead
                    var stalledSince = System.currentTimeMillis()

                    while (isActive && !stopSpeakRequested && speakGeneration == myGeneration &&
                        System.currentTimeMillis() < waitDeadline
                    ) {
                        val playState = runCatching { currentTrack.playState }.getOrDefault(AudioTrack.PLAYSTATE_STOPPED)
                        if (playState == AudioTrack.PLAYSTATE_STOPPED) break
                        val head = runCatching { currentTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL }
                            .getOrDefault(totalFramesWritten)
                        if (head >= totalFramesWritten) break
                        val now = System.currentTimeMillis()
                        if (head > lastHead) {
                            lastHead = head
                            stalledSince = now
                        } else if (now - stalledSince > 700L && head >= totalFramesWritten - 1024L) {
                            break
                        }
                        delay(35L)
                    }
                    releaseTrack(currentTrack)
                    if (activeAudioTrack === currentTrack) activeAudioTrack = null

                    if (failedAtChunkIndex in chunks.indices && !stopSpeakRequested && speakGeneration == myGeneration) {
                        val remaining = chunks.drop(failedAtChunkIndex).joinToString(" ")
                        Log.w(TAG, "Continuing remaining ${chunks.size - failedAtChunkIndex} chunks via system TTS.")
                        mainHandler.post {
                            if (!stopSpeakRequested && speakGeneration == myGeneration) {
                                speakWithSystemTts(remaining, "${utteranceId}_rem", playCue = !spokeStartCueInTrack)
                            } else {
                                _isSpeaking.value = false
                            }
                        }
                    } else if (speakGeneration == myGeneration) {
                        if (!stopSpeakRequested && isActive) {
                            runCatching { playPcmBuffer(speakingFinishedCuePcm, TTS_SAMPLE_RATE) }
                        }
                        mainHandler.post {
                            if (speakGeneration == myGeneration) {
                                _isSpeaking.value = false
                                val cb = pendingUtteranceCallback
                                pendingUtteranceCallback = null
                                if (!stopSpeakRequested) {
                                    cb?.invoke()
                                }
                            }
                        }
                    }
                } else {
                    releaseTrack(track)
                    if (activeAudioTrack === track) activeAudioTrack = null
                    consecutiveNeuralTtsFailures++
                    if (consecutiveNeuralTtsFailures >= 2 && ttsReady) {
                        neuralTtsCooldownUntilMs = System.currentTimeMillis() + 3 * 60_000L
                    }
                    Log.w(TAG, "Gemini Neural TTS unavailable for voice=$voice; falling back to system TTS.")
                    if (isActive && !stopSpeakRequested && speakGeneration == myGeneration) {
                        mainHandler.post {
                            if (!stopSpeakRequested && speakGeneration == myGeneration) {
                                speakWithSystemTts(spokenText, utteranceId, playCue = !spokeStartCueInTrack)
                            } else {
                                _isSpeaking.value = false
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                releaseTrack(track)
                if (activeAudioTrack === track) activeAudioTrack = null
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini Neural TTS failed unexpectedly, falling back to system TTS", e)
                releaseTrack(track)
                if (activeAudioTrack === track) activeAudioTrack = null
                consecutiveNeuralTtsFailures++
                if (consecutiveNeuralTtsFailures >= 2 && ttsReady) {
                    neuralTtsCooldownUntilMs = System.currentTimeMillis() + 3 * 60_000L
                }
                if (isActive && !stopSpeakRequested && speakGeneration == myGeneration) {
                    mainHandler.post {
                        if (!stopSpeakRequested && speakGeneration == myGeneration) {
                            speakWithSystemTts(spokenText, utteranceId, playCue = !spokeStartCueInTrack)
                        } else {
                            _isSpeaking.value = false
                        }
                    }
                }
            }
        }
    }

    private fun applySoftFadeIn(pcm: ByteArray): ByteArray {
        val copy = pcm.copyOf()
        val fadeSamples = minOf(120, copy.size / 2)
        for (i in 0 until fadeSamples) {
            val lo = copy[i * 2].toInt() and 0xFF
            val hi = copy[i * 2 + 1].toInt()
            val sample = (hi shl 8) or lo
            val scaled = (sample * (i.toFloat() / fadeSamples)).toInt()
            copy[i * 2] = (scaled and 0xFF).toByte()
            copy[i * 2 + 1] = ((scaled shr 8) and 0xFF).toByte()
        }
        return copy
    }

    private fun normalizeTextForSpeech(rawText: String, localeTag: String): String {
        val isBn = localeTag.startsWith("bn")
        var clean = rawText
            .replace(Regex("""Jarvis_[A-Z]+_\d{8}_\d{6}(?:_\d{3})?\.(pdf|docx|xlsx)"""), if (isBn) "ডকুমেন্ট ফাইল" else "document file")
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace("->", if (isBn) " থেকে সঠিক হলো " else " to ")
            .replace("•", ", ")
            .replace("|", ", ")
            .replace(Regex("""(?m)^\s*[-*#]+\s*"""), "")

        if (isBn) {
            clean = clean
                .replace("Downloads/JarvisVoice", "ডাউনলোডস জার্ভিস ভয়েস")
                .replace("Pictures/JarvisVoice", "পিকচার্স জার্ভিস ভয়েস")
                .replace(Regex("""\bApp Check\b""", RegexOption.IGNORE_CASE), "অ্যাপ চেক")
                .replace(Regex("""\bFirebase\b""", RegexOption.IGNORE_CASE), "ফায়ারবেস")
                .replace(Regex("""\bMicrosoft Word\b""", RegexOption.IGNORE_CASE), "মাইক্রোসফট ওয়ার্ড")
                .replace(Regex("""\bMicrosoft Excel\b""", RegexOption.IGNORE_CASE), "মাইক্রোসফট এক্সেল")
                .replace(Regex("""\bMicrosoft\b""", RegexOption.IGNORE_CASE), "মাইক্রোসফট")
                .replace(Regex("""\bWhatsApp\b""", RegexOption.IGNORE_CASE), "হোয়াটসঅ্যাপ")
                .replace(Regex("""\bMessenger\b""", RegexOption.IGNORE_CASE), "মেসেঞ্জার")
                .replace(Regex("""\bYouTube\b""", RegexOption.IGNORE_CASE), "ইউটিউব")
                .replace(Regex("""\bGoogle\b""", RegexOption.IGNORE_CASE), "গুগল")
                .replace(Regex("""\bChrome\b""", RegexOption.IGNORE_CASE), "ক্রোম")
                .replace(Regex("""\bJarvis Voice\b""", RegexOption.IGNORE_CASE), "জার্ভিস ভয়েস")
                .let { s ->
                    if (isDefaultJarvisName(customAssistantName)) {
                        s.replace(Regex("""\bJarvis\b""", RegexOption.IGNORE_CASE), "জার্ভিস")
                    } else s
                }
                .replace(Regex("""\bWord\b""", RegexOption.IGNORE_CASE), "ওয়ার্ড")
                .replace(Regex("""\bExcel\b""", RegexOption.IGNORE_CASE), "এক্সেল")
                .replace(Regex("""\.docx\b""", RegexOption.IGNORE_CASE), " ডকএক্স")
                .replace(Regex("""\.xlsx\b""", RegexOption.IGNORE_CASE), " এক্সেল")
                .replace(Regex("""\.pdf\b""", RegexOption.IGNORE_CASE), " পিডিএফ")
                .replace(Regex("""\bPDF\b""", RegexOption.IGNORE_CASE), "পিডিএফ")
                .replace(Regex("""\bSMS\b""", RegexOption.IGNORE_CASE), "এসএমএস")
                .replace(Regex("""\bOTP\b""", RegexOption.IGNORE_CASE), "ওটিপি")
                .replace(Regex("""\bWi-?Fi\b""", RegexOption.IGNORE_CASE), "ওয়াইফাই")
                .replace(Regex("""\bAI\b"""), "এআই")
                .replace(Regex("""\bPIN\b""", RegexOption.IGNORE_CASE), "পিন")
                .replace(Regex("""\bSIM\b""", RegexOption.IGNORE_CASE), "সিম")
                .replace(Regex("""\bGPS\b""", RegexOption.IGNORE_CASE), "জিপিএস")
                .replace(Regex("""\bATM\b""", RegexOption.IGNORE_CASE), "এটিএম")
                .replace(Regex("""\bUSB\b""", RegexOption.IGNORE_CASE), "ইউএসবি")
                .replace(Regex("""\bMB\b""", RegexOption.IGNORE_CASE), "মেগাবাইট")
                .replace(Regex("""\bGB\b""", RegexOption.IGNORE_CASE), "গিগাবাইট")
                .replace(Regex("""\bKB\b""", RegexOption.IGNORE_CASE), "কিলোবাইট")
                .replace(Regex("""\bimo\b""", RegexOption.IGNORE_CASE), "ইমো")
                .replace(Regex("""(\d+)\s*%""")) { "${it.groupValues[1]} শতাংশ" }
                .replace("%", " শতাংশ")
                .replace("&", " এবং ")
                .replace(Regex("""(\d{1,2}):(\d{2})\s*(AM|PM|am|pm)""")) { m ->
                    "${m.groupValues[1]}টা ${m.groupValues[2]} মিনিট"
                }
        }

        clean = clean
            .replace("\"", "")
            .replace(Regex("""\n+"""), if (isBn) "। " else ". ")
            .replace(Regex("""[।.]{2,}"""), if (isBn) "।" else ".")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()

        // Preserve full long text cleanly; raise cap to 45k chars so long readings never get truncated prematurely
        return if (clean.length > 45_000) clean.substring(0, 45_000) else clean
    }

    private fun speakWithSystemTts(text: String, utteranceId: String, playCue: Boolean = false) {
        if (!ttsReady || playCue) {
            val prevJob = activeSpeakJob
            val prevCue = activeCueJob
            activeSpeakJob = audioScope.launch {
                runCatching { prevJob?.cancelAndJoin() }
                runCatching { prevCue?.join() }
                if (playCue && isActive && !stopSpeakRequested) {
                    runCatching { playPcmBuffer(speakingCuePcm, TTS_SAMPLE_RATE) }
                }
                var waited = 0
                while (!ttsReady && waited < 2500 && isActive && !stopSpeakRequested) {
                    delay(100L)
                    waited += 100
                }
                mainHandler.post {
                    if (ttsReady && !stopSpeakRequested) {
                        speakWithSystemTtsReady(text, utteranceId)
                    } else {
                        _isSpeaking.value = false
                        val cb = pendingUtteranceCallback
                        pendingUtteranceCallback = null
                        if (!stopSpeakRequested) cb?.invoke()
                    }
                }
            }
            return
        }
        speakWithSystemTtsReady(text, utteranceId)
    }

    private fun playTransitionCueNonBlocking(cuePcm: ByteArray) {
        val prevCue = activeCueJob
        activeCueJob = audioScope.launch {
            runCatching { prevCue?.cancelAndJoin() }
            if (isActive) {
                runCatching { playPcmBuffer(cuePcm, TTS_SAMPLE_RATE) }
            }
        }
    }

    private fun speakWithSystemTtsReady(text: String, utteranceId: String) {
        if (stopSpeakRequested) {
            _isSpeaking.value = false
            return
        }
        applySystemTtsLocale(currentLocaleTag)
        val cleanText = normalizeTextForSpeech(text, currentLocaleTag)
        val speakText = if (currentLocaleTag.startsWith("bn") && !hasOfflineBengaliTts) {
            romanizeBengaliForFallbackTts(cleanText)
        } else {
            cleanText
        }
        val chunks = splitSpeechChunks(speakText, maxChunkChars = 240)
        if (chunks.isEmpty()) {
            _isSpeaking.value = false
            val cb = pendingUtteranceCallback
            pendingUtteranceCallback = null
            cb?.invoke()
            return
        }

        val sessionId = ++systemTtsSessionId
        systemTtsChunks = chunks
        systemTtsBaseUtteranceId = "${utteranceId}_s$sessionId"
        systemTtsNextQueueIndex = 0
        systemTtsChunkLengths.clear()
        finalSystemUtteranceId = "${systemTtsBaseUtteranceId}_p${chunks.lastIndex}"

        var anyQueued = false
        // Windowed queueing (2 chunks at a time) ensures Android TTS engines never drop long multi-part queues
        val initialWindow = minOf(2, chunks.size)
        for (i in 0 until initialWindow) {
            if (enqueueSystemTtsChunkAt(i, flush = (i == 0))) {
                anyQueued = true
                systemTtsNextQueueIndex = i + 1
            }
        }

        if (!anyQueued) {
            cancelSystemTtsWatchdog()
            finalSystemUtteranceId = null
            systemTtsChunks = emptyList()
            systemTtsChunkLengths.clear()
            _isSpeaking.value = false
            val cb = pendingUtteranceCallback
            pendingUtteranceCallback = null
            cb?.invoke()
        } else {
            val firstLen = chunks.firstOrNull()?.length ?: 240
            scheduleSystemTtsWatchdog(computeWatchdogTimeoutMs(firstLen))
        }
    }

    private fun enqueueNextSystemTtsChunk() {
        while (systemTtsNextQueueIndex < systemTtsChunks.size) {
            val idx = systemTtsNextQueueIndex++
            if (enqueueSystemTtsChunkAt(idx, flush = false)) {
                return
            }
        }
    }

    private fun enqueueSystemTtsChunkAt(idx: Int, flush: Boolean): Boolean {
        val chunk = systemTtsChunks.getOrNull(idx) ?: return false
        val chunkId = "${systemTtsBaseUtteranceId}_p$idx"
        systemTtsChunkLengths[chunkId] = chunk.length
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, chunkId)
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val res = tts?.speak(chunk, mode, params, chunkId)
        return res == TextToSpeech.SUCCESS
    }

    private fun scheduleSystemTtsWatchdog(timeoutMs: Long = 35_000L) {
        cancelSystemTtsWatchdog()
        val runnable = Runnable {
            if (_isSpeaking.value && !stopSpeakRequested) {
                Log.w(TAG, "System TTS watchdog triggered after missing utterance callback.")
                finishSystemTtsPlayback()
            }
        }
        systemTtsWatchdogRunnable = runnable
        mainHandler.postDelayed(runnable, timeoutMs)
    }

    private fun cancelSystemTtsWatchdog() {
        systemTtsWatchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        systemTtsWatchdogRunnable = null
    }

    fun stopSpeaking() {
        mainHandler.post { stopSpeakingInternal() }
    }

    private fun stopSpeakingInternal() {
        stopSpeakRequested = true
        speakGeneration++
        systemTtsSessionId++
        cancelSystemTtsWatchdog()
        finalSystemUtteranceId = null
        systemTtsChunks = emptyList()
        systemTtsBaseUtteranceId = ""
        systemTtsNextQueueIndex = 0
        systemTtsChunkLengths.clear()
        pendingUtteranceCallback = null
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        activeCueJob?.cancel()
        activeCueJob = null
        releaseTrack(activeAudioTrack)
        activeAudioTrack = null
        runCatching { tts?.stop() }
        _isSpeaking.value = false
    }

    private fun createStreamingAudioTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(max(minBuf * 4, 32768))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private suspend fun playPcmBuffer(pcm: ByteArray, sampleRate: Int) {
        val track = createStreamingAudioTrack(sampleRate)
        activeAudioTrack = track
        try {
            track.play()
            var offset = 0
            while (offset < pcm.size) {
                val written = track.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
            }
            track.stop()
            val durationMs = ((pcm.size / 2L) * 1000L) / sampleRate
            delay(durationMs + 60L)
        } finally {
            releaseTrack(track)
            if (activeAudioTrack === track) activeAudioTrack = null
        }
    }

    private fun releaseTrack(track: AudioTrack?) {
        if (track == null) return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
            }
            track.flush()
            track.release()
        }
    }

    private fun parseSampleRate(mimeType: String): Int? {
        val match = Regex("""rate=(\d+)""").find(mimeType) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 8000..48000 }
    }

    private fun synthesizeActivationChimePcm(): ByteArray {
        return synthesizeTwoToneCuePcm(firstFreqHz = 523.25, secondFreqHz = 784.0, noteSeconds = 0.065, amplitude = 0.34)
    }

    private fun synthesizeListeningCuePcm(): ByteArray {
        return synthesizeTwoToneCuePcm(firstFreqHz = 659.25, secondFreqHz = 987.77, noteSeconds = 0.055, amplitude = 0.28)
    }

    private fun synthesizeListeningEndedCuePcm(): ByteArray {
        return synthesizeTwoToneCuePcm(firstFreqHz = 830.61, secondFreqHz = 622.25, noteSeconds = 0.042, amplitude = 0.26)
    }

    private fun synthesizeSpeakingCuePcm(): ByteArray {
        return synthesizeTwoToneCuePcm(firstFreqHz = 392.0, secondFreqHz = 523.25, noteSeconds = 0.055, amplitude = 0.26)
    }

    private fun synthesizeSpeakingFinishedCuePcm(): ByteArray {
        return synthesizeTwoToneCuePcm(firstFreqHz = 523.25, secondFreqHz = 349.23, noteSeconds = 0.060, amplitude = 0.24)
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun cancelWakeTimers() {
        wakeRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        wakeRestartRunnable = null
        partialWakeRunnable?.let { mainHandler.removeCallbacks(it) }
        partialWakeRunnable = null
    }

    private fun scheduleWakeRestart(delayMs: Long = 350L, recreate: Boolean = false) {
        wakeRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        if (!wakeModeActive || _isSpeaking.value || _isListening.value) return
        val runnable = Runnable {
            if (wakeModeActive && !_isSpeaking.value && !_isListening.value) {
                if (useVadWakeFallback || isNetworkAvailable()) {
                    startVadWakeMonitor()
                } else {
                    val locale = recognitionLocaleOverride ?: currentLocaleTag
                    if (recreate) {
                        recreateAndStartRecognizer(locale)
                    } else {
                        startRecognizerSession(locale)
                    }
                }
            }
        }
        wakeRestartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun schedulePartialWakeTrigger(remainder: String?) {
        partialWakeRunnable?.let { mainHandler.removeCallbacks(it) }
        val delayMs = if (remainder.isNullOrBlank()) 550L else 950L
        val runnable = Runnable {
            if (wakeModeActive && !wakeTriggeredThisSession) {
                triggerWakeWord(remainder)
            }
        }
        partialWakeRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun triggerWakeWord(remainder: String?) {
        if (wakeTriggeredThisSession) return
        wakeTriggeredThisSession = true
        consecutiveSrFailures = 0
        stopAllListeningInternal()
        onWakeWordDetectedCallback?.invoke(remainder)
    }

    private fun extractAfterWakeWord(candidates: List<String>): Pair<Boolean, String?> {
        for (raw in candidates) {
            val res = extractAfterWakeWordSingle(raw)
            if (res.first) return res
        }
        return false to null
    }

    private fun extractAfterWakeWordSingle(raw: String): Pair<Boolean, String?> {
        return extractAfterCustomWakeWord(raw, customAssistantName)
    }

    private fun nextFallbackLocale(failedLocale: String): String? {
        return when (failedLocale) {
            "bn-BD" -> "bn-IN"
            "bn-IN" -> "en-US"
            else -> null
        }
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!wakeModeActive) {
                _isListening.value = true
            }
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (normalized > peakRmsInSession) {
                peakRmsInSession = normalized
            }
            _rmsLevel.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            if (!wakeModeActive) {
                _isListening.value = false
            }
            _rmsLevel.value = 0f
        }

        override fun onError(error: Int) {
            recognizerSessionActive = false
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialTranscript.value = ""

            val activeLocale = recognitionLocaleOverride ?: currentLocaleTag
            if (error == 12 || error == 13) {
                val fallback = nextFallbackLocale(activeLocale)
                if (fallback != null) {
                    Log.w(TAG, "SpeechRecognizer locale $activeLocale unavailable (err=$error), switching to $fallback")
                    recognitionLocaleOverride = fallback
                    if (wakeModeActive) {
                        scheduleWakeRestart(delayMs = 250L, recreate = true)
                    } else {
                        recreateAndStartRecognizer(fallback)
                    }
                    return
                }
            }

            if (wakeModeActive) {
                if (wakeTriggeredThisSession) return
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        wakeModeActive = false
                        _isWakeWordListening.value = false
                        onSpeechError?.invoke(
                            if (currentLocaleTag.startsWith("bn")) "মাইক্রোফোন অনুমতি প্রয়োজন।"
                            else "Microphone permission required."
                        )
                    }
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        // Normal idle timeout when quiet
                        scheduleWakeRestart(delayMs = 300L, recreate = false)
                    }
                    SpeechRecognizer.ERROR_NO_MATCH -> {
                        if (peakRmsInSession > 0.12f) {
                            consecutiveSrFailures++
                        }
                        if (consecutiveSrFailures >= 1 && isNetworkAvailable()) {
                            Log.w(TAG, "SpeechRecognizer missed soft speech; switching wake-word to AudioRecord VAD fallback.")
                            useVadWakeFallback = true
                            scheduleWakeRestart(delayMs = 200L, recreate = false)
                        } else {
                            scheduleWakeRestart(delayMs = 300L, recreate = false)
                        }
                    }
                    else -> {
                        consecutiveSrFailures++
                        if (consecutiveSrFailures >= 1 && isNetworkAvailable()) {
                            Log.w(TAG, "SpeechRecognizer failing (err=$error); switching wake-word to AudioRecord VAD fallback.")
                            useVadWakeFallback = true
                            scheduleWakeRestart(delayMs = 250L, recreate = false)
                        } else {
                            scheduleWakeRestart(delayMs = 550L, recreate = true)
                        }
                    }
                }
                return
            }

            if (isContinuousCaptureSession &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                val silentCb = onSilentTimeoutCallback
                if (silentCb != null) {
                    silentCb.invoke()
                    return
                }
            }

            val isBn = currentLocaleTag.startsWith("bn")
            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH ->
                    if (isBn) "স্পষ্ট শুনতে পাইনি, আবার বলুন বা নিচে লিখুন।" else "Didn't catch that. Try again or type below."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    if (isBn) "কোনো কথা শোনা যায়নি।" else "No speech detected."
                SpeechRecognizer.ERROR_AUDIO ->
                    if (isBn) "অডিও রেকগনিশনে সমস্যা হয়েছে।" else "Audio recording error."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    if (isBn) "স্পিচ রিকগনিশনে নেটওয়ার্ক সমস্যা হয়েছে।" else "Network error during speech recognition."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    if (isBn) "মাইক্রোফোন অনুমতি প্রয়োজন।" else "Microphone permission required."
                else ->
                    if (isBn) "ভয়েস ইনপুট নেওয়া যায়নি।" else "Speech recognition error ($error)."
            }
            onSpeechError?.invoke(message)
        }

        override fun onResults(results: Bundle?) {
            recognizerSessionActive = false
            consecutiveSrFailures = 0
            _isListening.value = false
            _rmsLevel.value = 0f
            val candidates = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val text = candidates.firstOrNull().orEmpty()
            _partialTranscript.value = ""

            if (wakeModeActive) {
                if (wakeTriggeredThisSession) return
                val (matched, remainder) = extractAfterWakeWord(candidates)
                if (matched) {
                    triggerWakeWord(remainder)
                } else {
                    scheduleWakeRestart(delayMs = 250L, recreate = false)
                }
                return
            }

            if (text.isNotEmpty()) {
                playTransitionCueNonBlocking(listeningEndedCuePcm)
                onFinalSpeechResult?.invoke(text)
            } else {
                onError(SpeechRecognizer.ERROR_NO_MATCH)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val candidates = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val partial = candidates.firstOrNull().orEmpty()
            if (partial.isNotEmpty()) {
                if (!wakeModeActive) {
                    _partialTranscript.value = partial
                } else if (!wakeTriggeredThisSession) {
                    val (matched, remainder) = extractAfterWakeWord(candidates)
                    if (matched) {
                        _partialTranscript.value = partial
                        schedulePartialWakeTrigger(remainder)
                    }
                }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    fun destroy() {
        mainHandler.post {
            stopAllListeningInternal()
            activeSpeakJob?.cancel()
            audioScope.cancel()
            releaseTrack(activeAudioTrack)
            activeAudioTrack = null
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
        }
    }

    companion object {
        private val FEMALE_VOICES = setOf("Aoede", "Kore", "Leda", "Zephyr")

        private val DEFAULT_JARVIS_WAKE_TOKENS = listOf(
            "ও জার্ভিস",
            "ও যার বেস",
            "হেই জার্ভিস",
            "হেই যার বেস",
            "হে জার্ভিস",
            "হ্যালো জার্ভিস",
            "হ্যালো যার বেস",
            "হাই জার্ভিস",
            "এই জার্ভিস",
            "এই যার বেস",
            "জার্ভিস",
            "জারভিস",
            "জার্বিস",
            "জারবিস",
            "জার্ভিচ",
            "জারভিচ",
            "জার্ভিশ",
            "জারভীস",
            "জার্ভেস",
            "জারভেস",
            "যার বেস",
            "যার বেশ",
            "যার বেচ",
            "যার ভেস",
            "যার বিষ",
            "জার বেস",
            "জার বেশ",
            "জার বেচ",
            "জার বিষ",
            "যার ভিস",
            "যার বিস",
            "যার বিশ",
            "যারভিস",
            "যারভিশ",
            "যারবিস",
            "যারবেস",
            "জারবেস",
            "দারভিস",
            "চারভিস",
            "চার বেস",
            "চার বিষ",
            "শারভিস",
            "চার পিস",
            "জাবিস",
            "জারবিশ",
            "hey jarvis",
            "hi jarvis",
            "ok jarvis",
            "hello jarvis",
            "jarvis",
            "jarvish",
            "jarves",
            "jarvesh",
            "jar base",
            "yar base",
            "javis",
            "jarbis",
            "garvis",
            "charvis",
            "jervis",
            "yarvis",
            "zarvis",
            "service"
        )

        fun isDefaultJarvisName(name: String): Boolean {
            val clean = name.trim().lowercase(Locale.ROOT)
            return clean.isEmpty() || clean in setOf(
                "jarvis", "জার্ভিস", "জারভিস", "জারবিস", "যার বেস", "যার বিষ", "জার বেস"
            )
        }

        private fun normalizeWakePhonetic(input: String): String {
            return input.trim()
                .lowercase(Locale.ROOT)
                .replace('শ', 'স')
                .replace('ষ', 'স')
                .replace('য', 'জ')
                .replace('ভ', 'ব')
                .replace('চ', 'স')
                .replace('ী', 'ি')
                .replace('ূ', 'ু')
                .replace('ণ', 'ন')
                .replace("ড়", "র")
                .replace("ঢ়", "র")
                .replace("য়", "য়")
                .replace("র্", "র")
                .replace("ph", "f")
                .replace("v", "b")
                .replace("z", "j")
        }

        private fun editDistanceWithin(a: String, b: String, maxDist: Int): Boolean {
            if (abs(a.length - b.length) > maxDist) return false
            if (a == b) return true
            val dp = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                var prev = dp[0]
                dp[0] = i
                var minRow = dp[0]
                for (j in 1..b.length) {
                    val temp = dp[j]
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                    prev = temp
                    if (dp[j] < minRow) minRow = dp[j]
                }
                if (minRow > maxDist) return false
            }
            return dp[b.length] <= maxDist
        }

        fun extractAfterCustomWakeWord(raw: String, customAssistantName: String): Pair<Boolean, String?> {
            val trimmedRaw = raw.trim()
            val lower = trimmedRaw.lowercase(Locale.ROOT)
            if (lower.isEmpty()) return false to null

            if (isDefaultJarvisName(customAssistantName)) {
                for (token in DEFAULT_JARVIS_WAKE_TOKENS) {
                    val idx = lower.indexOf(token)
                    if (idx >= 0) {
                        val remainder = trimmedRaw.substring(idx + token.length)
                            .trim()
                            .trimStart(',', '।', '.', ':', '-', ' ')
                            .trim()
                        return true to remainder.ifBlank { null }
                    }
                }
                // Phonetic tolerance for Bengali ASR variations (e.g. "যার বেছ", "জারভেস", "jarves")
                val defaultSkeletons = listOf("জারবিস", "জারবেস", "jarbis", "jarbes")
                val wordMatches = Regex("""[^\s,।.!?:;'"-]+""").findAll(trimmedRaw).toList()
                for ((i, m) in wordMatches.withIndex()) {
                    val singleSkel = normalizeWakePhonetic(m.value)
                    if (singleSkel.length >= 5 && defaultSkeletons.any { editDistanceWithin(singleSkel, it, 1) }) {
                        val remainder = trimmedRaw.substring(m.range.last + 1)
                            .trim()
                            .trimStart(',', '।', '.', ':', '-', ' ')
                            .trim()
                        return true to remainder.ifBlank { null }
                    }
                    if (i + 1 < wordMatches.size) {
                        val twoWord = m.value + wordMatches[i + 1].value
                        val pairSkel = normalizeWakePhonetic(twoWord)
                        if (pairSkel.length >= 5 && defaultSkeletons.any { editDistanceWithin(pairSkel, it, 1) }) {
                            val remainder = trimmedRaw.substring(wordMatches[i + 1].range.last + 1)
                                .trim()
                                .trimStart(',', '।', '.', ':', '-', ' ')
                                .trim()
                            return true to remainder.ifBlank { null }
                        }
                    }
                }
                return false to null
            }

            val customClean = customAssistantName.trim().lowercase(Locale.ROOT)
            val customTokens = listOf(
                "ও $customClean",
                "এই $customClean",
                "হেই $customClean",
                "হে $customClean",
                "হ্যালো $customClean",
                "হাই $customClean",
                "hey $customClean",
                "hi $customClean",
                "hello $customClean",
                "ok $customClean",
                customClean
            )
            for (token in customTokens) {
                val idx = lower.indexOf(token)
                if (idx >= 0) {
                    val remainder = trimmedRaw.substring(idx + token.length)
                        .trim()
                        .trimStart(',', '।', '.', ':', '-', ' ')
                        .trim()
                    return true to remainder.ifBlank { null }
                }
            }

            // Single-word phonetic / light spelling tolerance for custom Bengali/English assistant names
            val targetSkeleton = normalizeWakePhonetic(customClean).replace(Regex("""[\s\-_]+"""), "")
            if (targetSkeleton.length >= 3 && !customClean.contains(' ')) {
                val wordMatches = Regex("""[^\s,।.!?:;'"-]+""").findAll(trimmedRaw).toList()
                for (m in wordMatches) {
                    val candSkeleton = normalizeWakePhonetic(m.value)
                    val maxDist = if (targetSkeleton.length >= 4) 1 else 0
                    if (candSkeleton == targetSkeleton ||
                        (maxDist > 0 && editDistanceWithin(candSkeleton, targetSkeleton, maxDist))
                    ) {
                        val remainder = trimmedRaw.substring(m.range.last + 1)
                            .trim()
                            .trimStart(',', '।', '.', ':', '-', ' ')
                            .trim()
                        return true to remainder.ifBlank { null }
                    }
                }
            }
            return false to null
        }

        fun isFemaleVoice(voiceName: String): Boolean {
            return FEMALE_VOICES.any { it.equals(voiceName.trim(), ignoreCase = true) }
        }

        internal fun synthesizeTwoToneCuePcm(
            firstFreqHz: Double,
            secondFreqHz: Double,
            noteSeconds: Double = 0.060,
            amplitude: Double = 0.28
        ): ByteArray {
            val sr = TTS_SAMPLE_RATE
            val noteSamples = (sr * noteSeconds).toInt().coerceAtLeast(1)
            val totalSamples = noteSamples * 2
            val pcm = ByteArray(totalSamples * 2)
            for (i in 0 until totalSamples) {
                val inSecond = i >= noteSamples
                val localIdx = if (inSecond) i - noteSamples else i
                val freq = if (inSecond) secondFreqHz else firstFreqHz
                val t = localIdx.toDouble() / sr
                val progress = localIdx.toDouble() / noteSamples
                val env = sin(PI * progress).coerceIn(0.0, 1.0)
                val sample = (sin(2.0 * PI * freq * t) * env * amplitude * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pcm[i * 2] = (sample and 0xFF).toByte()
                pcm[i * 2 + 1] = ((sample ushr 8) and 0xFF).toByte()
            }
            return pcm
        }

        internal fun matchesVoiceGenderCode(voiceName: String, features: Set<String>?, wantFemale: Boolean): Boolean {
            val lower = voiceName.lowercase(Locale.ROOT)
            val featuresJoined = features?.joinToString(" ")?.lowercase(Locale.ROOT).orEmpty()
            val voiceCode = Regex("""(?:^|-)x-([a-z0-9]+)(?:-|#|$)""")
                .find(lower)
                ?.groupValues
                ?.getOrNull(1)
                .orEmpty()
            val tokens = lower.split('-', '_', '#', '.', ' ').filter { it.isNotBlank() }

            val femaleCodes = setOf(
                "bnf", "bnd", "bna", "bnc", "bnx", "baf", "banf", "bap", "bas", "ban",
                "f00", "f01", "f02", "f03", "f04", "f05", "sfg", "tpf", "iog", "tpc", "xaf", "iol_f", "nwf",
                "gba", "gbc", "ena", "enc", "ene", "sfb"
            )
            val maleCodes = setOf(
                "bnm", "bne", "bnb", "bnj", "bin", "bam", "bad", "bar",
                "m00", "m01", "m02", "m03", "m04", "iom", "tpd", "iol", "iob", "xam",
                "gbb", "gbd", "rjs", "enb", "end"
            )

            val looksFemale = lower.contains("female") ||
                lower.contains("woman") ||
                featuresJoined.contains("female") ||
                lower.contains("-f-") ||
                lower.contains("_f_") ||
                lower.endsWith("f-local") ||
                lower.endsWith("f-network") ||
                voiceCode in femaleCodes ||
                tokens.any { it in femaleCodes }

            val looksMale = (lower.contains("male") && !lower.contains("female")) ||
                (featuresJoined.contains("male") && !featuresJoined.contains("female")) ||
                lower.contains("-m-") ||
                lower.contains("_m_") ||
                lower.endsWith("m-local") ||
                lower.endsWith("m-network") ||
                voiceCode in maleCodes ||
                tokens.any { it in maleCodes }

            return if (wantFemale) looksFemale && !looksMale else looksMale && !looksFemale
        }

        /**
         * Phonetic romanization fallback ONLY used when device offline TTS has no Bengali voice pack
         * and falls back to English Locale.US (prevents total silence on Bengali Unicode text).
         */
        internal fun romanizeBengaliForFallbackTts(text: String): String {
            if (text.none { it in '\u0980'..'\u09FF' }) return text
            val phraseNormalized = text
                .replace("আসসালামু আলাইকুম", "Assalamu Alaikum")
                .replace("ওয়ালাইকুম আসসালাম", "Walaikum Assalam")
                .replace("জার্ভিস", "Jarvis")
                .replace("জারভিস", "Jarvis")
                .replace("বস", "Boss")
                .replace("এসএমএস", "SMS")
                .replace("মিসড কল", "missed call")
                .replace("ফোন আসল", "phone aslo")
                .replace("ফোন গেল", "phone gelo")
                .replace("আসল", "aslo")
                .replace("গেল", "gelo")
                .replace("কীভাবে", "kibhabe")
                .replace("সাহায্য", "sahajjo")
                .replace("করতে পারি", "korte pari")
                .replace("ড়", "r")
                .replace("ঢ়", "rh")
                .replace("য়", "y")

            val charMap = mapOf(
                'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "ee", 'উ' to "u", 'ঊ' to "oo",
                'ঋ' to "ri", 'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
                'া' to "a", 'ি' to "i", 'ী' to "ee", 'ু' to "u", 'ূ' to "oo",
                'ৃ' to "ri", 'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou",
                'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
                'চ' to "ch", 'ছ' to "chh", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
                'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
                'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
                'প' to "p", 'ফ' to "f", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
                'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "sh", 'ষ' to "sh", 'স' to "s", 'হ' to "h",
                'ড়' to "r", 'ঢ়' to "rh", 'য়' to "y",
                'ৎ' to "t", 'ং' to "ng", 'ঃ' to "h", 'ঁ' to "n",
                '০' to "0", '১' to "1", '২' to "2", '৩' to "3", '৪' to "4",
                '৫' to "5", '৬' to "6", '৭' to "7", '৮' to "8", '৯' to "9",
                '।' to "."
            )
            val sb = StringBuilder(phraseNormalized.length * 2)
            for (i in phraseNormalized.indices) {
                val ch = phraseNormalized[i]
                when {
                    ch == '্' -> Unit
                    charMap.containsKey(ch) -> sb.append(charMap[ch])
                    ch in '\u0980'..'\u09FF' -> Unit
                    else -> sb.append(ch)
                }
            }
            return sb.toString().replace(Regex("""\s{2,}"""), " ").trim()
        }

        /**
         * Peak-safe software auto-gain normalization for quiet speech and whispers.
         * Amplifies low-volume 16-bit PCM cleanly (up to 14x) toward ~64% full scale without clipping.
         */
        internal fun normalizePcmForSoftSpeech(pcm: ByteArray): ByteArray {
            if (pcm.size < 4) return pcm
            val sampleCount = pcm.size / 2
            var maxAbs = 0
            for (i in 0 until sampleCount) {
                val lo = pcm[i * 2].toInt() and 0xFF
                val hi = pcm[i * 2 + 1].toInt()
                val sample = ((hi shl 8) or lo).toShort().toInt()
                val a = abs(sample)
                if (a > maxAbs) maxAbs = a
            }
            if (maxAbs < 110) return pcm

            val targetPeak = 21000.0
            val gain = min(14.0, targetPeak / maxAbs)
            if (gain <= 1.15) return pcm

            val out = pcm.copyOf()
            for (i in 0 until sampleCount) {
                val lo = out[i * 2].toInt() and 0xFF
                val hi = out[i * 2 + 1].toInt()
                val sample = ((hi shl 8) or lo).toShort().toInt()
                val boosted = (sample * gain).toInt().coerceIn(-32000, 32000)
                out[i * 2] = (boosted and 0xFF).toByte()
                out[i * 2 + 1] = ((boosted shr 8) and 0xFF).toByte()
            }
            return out
        }

        internal fun splitSpeechChunks(text: String, maxChunkChars: Int = 420): List<String> {
            val clean = text.trim()
            if (clean.isEmpty()) return emptyList()
            if (clean.length <= maxChunkChars) return listOf(clean)

            val chunks = mutableListOf<String>()
            var remaining = clean
            while (remaining.isNotEmpty()) {
                if (remaining.length <= maxChunkChars) {
                    chunks.add(remaining)
                    break
                }
                val window = remaining.substring(0, maxChunkChars)
                val sentenceCut = maxOf(
                    window.lastIndexOf('।'),
                    window.lastIndexOf('.'),
                    window.lastIndexOf('?'),
                    window.lastIndexOf('!')
                )
                val cutIdx = when {
                    sentenceCut >= maxChunkChars / 3 -> sentenceCut + 1
                    else -> {
                        val clauseCut = maxOf(
                            window.lastIndexOf(','),
                            window.lastIndexOf(';'),
                            window.lastIndexOf(' ')
                        )
                        if (clauseCut >= maxChunkChars / 4) clauseCut + 1 else maxChunkChars
                    }
                }
                val part = remaining.substring(0, cutIdx).trim()
                if (part.isNotEmpty()) {
                    chunks.add(part)
                }
                remaining = remaining.substring(cutIdx).trim()
            }
            return chunks
        }
    }
}

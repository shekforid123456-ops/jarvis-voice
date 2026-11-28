package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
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
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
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
    private var currentLocaleTag = "bn-BD"
    private var recognitionLocaleOverride: String? = null
    private var currentVoiceName = "Orus"
    @Volatile
    private var currentSpeechRate = 1.0f

    private val ttsModelsByVoice = mutableMapOf<String, GenerativeModel>()
    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    private var activeSpeakJob: Job? = null
    private var activeCaptureJob: Job? = null
    private var activeVadWakeJob: Job? = null

    @Volatile
    private var stopCaptureRequested = false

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
    private var onWakeWordDetectedCallback: ((String?) -> Unit)? = null
    private var onWakeAudioBurstCallback: (suspend (ByteArray) -> Pair<Boolean, String?>)? = null
    private var pendingUtteranceCallback: (() -> Unit)? = null

    private var wakeModeActive = false
    private var recognizerSessionActive = false
    private var wakeTriggeredThisSession = false
    private var consecutiveSrFailures = 0
    private var useVadWakeFallback = false
    private var peakRmsInSession = 0f

    private var wakeRestartRunnable: Runnable? = null
    private var partialWakeRunnable: Runnable? = null

    private val activationChimePcm: ByteArray by lazy { synthesizeActivationChimePcm() }

    init {
        initSystemTextToSpeech()
    }

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateTtsModel(voiceName: String): GenerativeModel {
        return synchronized(ttsModelsByVoice) {
            ttsModelsByVoice.getOrPut(voiceName) {
                Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = "gemini-3.1-flash-tts-preview",
                    generationConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.AUDIO)
                        speechConfig = SpeechConfig(voice = Voice(voiceName))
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
                        mainHandler.post { _isSpeaking.value = true }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            _isSpeaking.value = false
                            val callback = pendingUtteranceCallback
                            pendingUtteranceCallback = null
                            callback?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            _isSpeaking.value = false
                            val callback = pendingUtteranceCallback
                            pendingUtteranceCallback = null
                            callback?.invoke()
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post {
                            _isSpeaking.value = false
                            val callback = pendingUtteranceCallback
                            pendingUtteranceCallback = null
                            callback?.invoke()
                        }
                    }
                })
                _ttsAvailable.value = true
            } else {
                Log.w(TAG, "System TextToSpeech init status=$status; Gemini Neural Voice remains active.")
            }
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

    private fun applySystemTtsLocale(localeTag: String) {
        val engine = tts ?: return
        val wantFemale = isFemaleVoice(currentVoiceName)
        if (localeTag.startsWith("bn")) {
            val bdLocale = Locale.Builder().setLanguage("bn").setRegion("BD").build()
            val inLocale = Locale.Builder().setLanguage("bn").setRegion("IN").build()
            val bdResult = engine.setLanguage(bdLocale)
            val hasBd = bdResult != TextToSpeech.LANG_MISSING_DATA && bdResult != TextToSpeech.LANG_NOT_SUPPORTED
            val hasIn = if (!hasBd) {
                val inResult = engine.setLanguage(inLocale)
                inResult != TextToSpeech.LANG_MISSING_DATA && inResult != TextToSpeech.LANG_NOT_SUPPORTED
            } else false

            _isBengaliVoiceReady.value = hasBd || hasIn || isNetworkAvailable()
            if (!hasBd && !hasIn) {
                engine.setLanguage(Locale.US)
            } else {
                val bestVoice = runCatching {
                    engine.voices
                        ?.filter { it.locale.language == "bn" }
                        ?.sortedWith(
                            compareByDescending<android.speech.tts.Voice> { voiceMatchesGender(it.name, wantFemale) }
                                .thenByDescending { it.locale.country == "BD" }
                                .thenByDescending { it.quality }
                        )
                        ?.firstOrNull()
                }.getOrNull()
                if (bestVoice != null) {
                    engine.voice = bestVoice
                }
            }
        } else {
            engine.setLanguage(Locale.US)
            val bestEnVoice = runCatching {
                engine.voices
                    ?.filter { it.locale.language == "en" }
                    ?.sortedWith(
                        compareByDescending<android.speech.tts.Voice> { voiceMatchesGender(it.name, wantFemale) }
                            .thenByDescending { it.locale.country == "US" }
                            .thenByDescending { it.quality }
                    )
                    ?.firstOrNull()
            }.getOrNull()
            if (bestEnVoice != null) {
                engine.voice = bestEnVoice
            }
            _isBengaliVoiceReady.value = true
        }
        engine.setPitch(if (wantFemale) 1.08f else 0.94f)
        engine.setSpeechRate(currentSpeechRate)
    }

    private fun voiceMatchesGender(systemVoiceName: String, wantFemale: Boolean): Boolean {
        val lower = systemVoiceName.lowercase(Locale.ROOT)
        val looksFemale = lower.contains("female") || lower.contains("-f-") ||
            lower.endsWith("f-local") || lower.endsWith("f-network") ||
            lower.contains("bng-x-bnf") || lower.contains("bn-bd-x-ban")
        val looksMale = lower.contains("male") || lower.contains("-m-") ||
            lower.endsWith("m-local") || lower.endsWith("m-network") ||
            lower.contains("bng-x-bnm")
        return if (wantFemale) looksFemale && !looksMale else looksMale && !looksFemale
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
        onTextResult: (String) -> Unit,
        onAudioResult: (ByteArray) -> Unit,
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
            onFinalSpeechResult = onTextResult
            onFinalAudioResult = onAudioResult
            onSpeechError = onError
            onWakeWordDetectedCallback = null
            _partialTranscript.value = ""
            _rmsLevel.value = 0f

            if (isNetworkAvailable()) {
                startDirectAudioCapture(localeTag)
            } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
                recreateAndStartRecognizer(recognitionLocaleOverride ?: localeTag)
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
    private fun startDirectAudioCapture(localeTag: String) {
        stopCaptureRequested = false
        _isListening.value = true
        activeCaptureJob?.cancel()
        activeCaptureJob = audioScope.launch {
            val recorder = createAudioRecord()
            if (recorder == null) {
                Log.w(TAG, "AudioRecord unavailable; falling back to SpeechRecognizer.")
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

            val pcmOut = ByteArrayOutputStream()
            val frameShorts = ShortArray(320) // 20ms @ 16kHz
            val frameBytes = ByteArray(frameShorts.size * 2)
            var speechStarted = false
            var speechMs = 0
            var trailingSilenceMs = 0
            var elapsedMs = 0
            var noiseFloor = 260.0

            try {
                recorder.startRecording()
                while (isActive && !stopCaptureRequested) {
                    val read = recorder.read(frameShorts, 0, frameShorts.size)
                    if (read <= 0) {
                        delay(15L)
                        continue
                    }

                    val rms = computeRms(frameShorts, read)
                    val norm = ((rms - 120.0) / 3600.0).toFloat().coerceIn(0f, 1f)
                    _rmsLevel.value = norm

                    // Adapt ambient floor during initial 240ms or before speech starts
                    if (!speechStarted && elapsedMs < 240) {
                        noiseFloor = (noiseFloor * 0.7) + (rms * 0.3)
                    } else if (!speechStarted) {
                        noiseFloor = (noiseFloor * 0.94) + (rms * 0.06)
                    }

                    val speechThreshold = max(noiseFloor * 1.9, 280.0)
                    ByteBuffer.wrap(frameBytes, 0, read * 2)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .asShortBuffer()
                        .put(frameShorts, 0, read)

                    if (!speechStarted) {
                        // Keep short leading buffer in case speech is starting right now
                        if (pcmOut.size() > 16000) { // trim older than 0.5s pre-roll
                            val recent = pcmOut.toByteArray()
                            pcmOut.reset()
                            pcmOut.write(recent, recent.size - 8000, 8000)
                        }
                        pcmOut.write(frameBytes, 0, read * 2)

                        if (rms >= speechThreshold) {
                            speechStarted = true
                            speechMs = 20
                            trailingSilenceMs = 0
                        } else if (elapsedMs >= 4200) {
                            break
                        }
                    } else {
                        pcmOut.write(frameBytes, 0, read * 2)
                        if (rms >= speechThreshold * 0.75) {
                            speechMs += 20
                            trailingSilenceMs = 0
                        } else {
                            trailingSilenceMs += 20
                            if (trailingSilenceMs >= 680 && speechMs >= 160) {
                                break
                            }
                        }
                        if (elapsedMs >= 10_000) break
                    }
                    elapsedMs += 20
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AudioRecord capture error", e)
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                _rmsLevel.value = 0f
            }

            val rawPcm = pcmOut.toByteArray()
            val capturedSpeech = speechStarted && speechMs >= 140 && rawPcm.size > 3200
            mainHandler.post {
                _isListening.value = false
                if (capturedSpeech) {
                    val wav = wrapPcmAsWav(rawPcm, CAPTURE_SAMPLE_RATE)
                    onFinalAudioResult?.invoke(wav)
                } else if (!stopCaptureRequested) {
                    onSpeechError?.invoke(
                        if (localeTag.startsWith("bn")) "কোনো কথা শোনা যায়নি, আবার বলুন বা নিচে লিখুন।"
                        else "No speech detected. Please try again or type below."
                    )
                } else {
                    onSpeechError?.invoke("")
                }
            }
        }
    }

    /**
     * Starts continuous Wake-Word listening ("জার্ভিস" / "Jarvis"), both in foreground and locked screen.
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

            if (useVadWakeFallback || !SpeechRecognizer.isRecognitionAvailable(context)) {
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
            activeVadWakeJob = null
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
        activeVadWakeJob = null
        stopCaptureRequested = true
        activeCaptureJob?.cancel()
        activeCaptureJob = null
        destroyRecognizer()
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    @SuppressLint("MissingPermission")
    private fun startVadWakeMonitor() {
        destroyRecognizer()
        activeVadWakeJob?.cancel()
        activeVadWakeJob = audioScope.launch {
            while (isActive && wakeModeActive && !_isSpeaking.value && !_isListening.value) {
                val wav = captureSingleWakeBurst() ?: break
                if (!wakeModeActive || _isSpeaking.value || _isListening.value) break

                val checker = onWakeAudioBurstCallback
                if (checker != null && isNetworkAvailable()) {
                    val (isWake, remainder) = checker(wav)
                    if (isWake && wakeModeActive) {
                        mainHandler.post {
                            if (wakeModeActive && !wakeTriggeredThisSession) {
                                triggerWakeWord(remainder)
                            }
                        }
                        break
                    }
                }
            }
            _rmsLevel.value = 0f
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureSingleWakeBurst(): ByteArray? {
        val recorder = createAudioRecord() ?: run {
            Log.w(TAG, "VAD wake AudioRecord unavailable")
            mainHandler.post {
                _isWakeWordListening.value = false
                wakeModeActive = false
            }
            return null
        }

        val frameShorts = ShortArray(320) // 20ms @ 16kHz
        val frameBytes = ByteArray(frameShorts.size * 2)
        val preRollMaxBytes = 14400 // ~450ms pre-roll
        val preRoll = ByteArrayOutputStream()
        val speechBuf = ByteArrayOutputStream()
        var noiseFloor = 280.0
        var speaking = false
        var speechMs = 0
        var silenceMs = 0

        try {
            recorder.startRecording()
            while (audioScope.isActive && wakeModeActive && !_isSpeaking.value && !_isListening.value) {
                val read = recorder.read(frameShorts, 0, frameShorts.size)
                if (read <= 0) {
                    delay(20L)
                    continue
                }
                val rms = computeRms(frameShorts, read)
                _rmsLevel.value = ((rms - 120.0) / 3600.0).toFloat().coerceIn(0f, 0.6f)

                ByteBuffer.wrap(frameBytes, 0, read * 2)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .asShortBuffer()
                    .put(frameShorts, 0, read)

                if (!speaking) {
                    noiseFloor = (noiseFloor * 0.96) + (rms * 0.04)
                    val threshold = max(noiseFloor * 2.3, 360.0)
                    if (preRoll.size() > preRollMaxBytes) {
                        val prev = preRoll.toByteArray()
                        preRoll.reset()
                        preRoll.write(prev, prev.size - preRollMaxBytes / 2, preRollMaxBytes / 2)
                    }
                    preRoll.write(frameBytes, 0, read * 2)

                    if (rms >= threshold) {
                        speaking = true
                        speechMs = 20
                        silenceMs = 0
                        speechBuf.reset()
                        speechBuf.write(preRoll.toByteArray())
                    }
                } else {
                    speechBuf.write(frameBytes, 0, read * 2)
                    val threshold = max(noiseFloor * 1.9, 340.0)
                    if (rms >= threshold) {
                        speechMs += 20
                        silenceMs = 0
                    } else {
                        silenceMs += 20
                    }

                    if ((silenceMs >= 460 && speechMs >= 150) || speechBuf.size() >= 76800) {
                        val pcm = speechBuf.toByteArray()
                        if (pcm.size > 6400) {
                            return wrapPcmAsWav(pcm, CAPTURE_SAMPLE_RATE)
                        }
                        speaking = false
                        speechMs = 0
                        silenceMs = 0
                        preRoll.reset()
                        speechBuf.reset()
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "VAD wake capture error", e)
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            _rmsLevel.value = 0f
        }
        return null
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
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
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
            _isSpeaking.value = true

            activeSpeakJob = audioScope.launch {
                try {
                    playPcmBuffer(activationChimePcm, TTS_SAMPLE_RATE)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Activation chime skipped", e)
                } finally {
                    mainHandler.post {
                        _isSpeaking.value = false
                        onDone()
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
            pendingUtteranceCallback = onFinished
            _isSpeaking.value = true

            if (isNetworkAvailable()) {
                speakWithGeminiNeuralTts(text, utteranceId)
            } else {
                speakWithSystemTts(text, utteranceId)
            }
        }
    }

    private fun speakWithGeminiNeuralTts(text: String, utteranceId: String) {
        val voice = currentVoiceName
        activeSpeakJob = audioScope.launch {
            var track: AudioTrack? = null
            var totalFramesWritten = 0L
            var sampleRate = TTS_SAMPLE_RATE
            var receivedAnyAudio = false

            try {
                val model = getOrCreateTtsModel(voice)
                withTimeout(14_000L) {
                    model.generateContentStream(text).collect { chunk ->
                        val parts = chunk.candidates.firstOrNull()?.content?.parts.orEmpty()
                        for (part in parts) {
                            if (part is InlineDataPart && part.mimeType.startsWith("audio/")) {
                                val pcm = part.inlineData
                                if (pcm.isEmpty()) continue

                                if (track == null) {
                                    sampleRate = parseSampleRate(part.mimeType) ?: TTS_SAMPLE_RATE
                                    val newTrack = createStreamingAudioTrack(sampleRate)
                                    val speed = currentSpeechRate.coerceIn(0.8f, 1.3f)
                                    if (speed != 1.0f) {
                                        runCatching {
                                            newTrack.playbackParams = newTrack.playbackParams.setSpeed(speed)
                                        }
                                    }
                                    track = newTrack
                                    activeAudioTrack = newTrack
                                    newTrack.play()
                                }

                                val currentTrack = track ?: continue
                                receivedAnyAudio = true
                                var offset = 0
                                while (offset < pcm.size && isActive) {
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
                        }
                    }
                }

                val currentTrack = track
                if (receivedAnyAudio && currentTrack != null) {
                    runCatching { currentTrack.stop() }
                    val speedFactor = currentSpeechRate.coerceIn(0.8f, 1.3f)
                    val expectedDurationMs = ((totalFramesWritten * 1000L) / max(sampleRate, 8000) / speedFactor).toLong()
                    val waitDeadline = System.currentTimeMillis() + expectedDurationMs + 600L
                    while (isActive && System.currentTimeMillis() < waitDeadline) {
                        val head = runCatching { currentTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL }
                            .getOrDefault(totalFramesWritten)
                        if (head >= totalFramesWritten) break
                        delay(35L)
                    }
                    releaseTrack(currentTrack)
                    activeAudioTrack = null
                    mainHandler.post {
                        _isSpeaking.value = false
                        val cb = pendingUtteranceCallback
                        pendingUtteranceCallback = null
                        cb?.invoke()
                    }
                } else {
                    releaseTrack(track)
                    activeAudioTrack = null
                    Log.w(TAG, "Gemini TTS returned no audio chunks; falling back to system TTS.")
                    mainHandler.post { speakWithSystemTts(text, utteranceId) }
                }
            } catch (e: CancellationException) {
                releaseTrack(track)
                activeAudioTrack = null
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini Neural TTS failed, falling back to system TTS", e)
                releaseTrack(track)
                activeAudioTrack = null
                mainHandler.post { speakWithSystemTts(text, utteranceId) }
            }
        }
    }

    private fun speakWithSystemTts(text: String, utteranceId: String) {
        if (!ttsReady) {
            _isSpeaking.value = false
            val cb = pendingUtteranceCallback
            pendingUtteranceCallback = null
            cb?.invoke()
            return
        }
        applySystemTtsLocale(currentLocaleTag)
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        val res = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (res == TextToSpeech.ERROR) {
            _isSpeaking.value = false
            val cb = pendingUtteranceCallback
            pendingUtteranceCallback = null
            cb?.invoke()
        }
    }

    fun stopSpeaking() {
        mainHandler.post { stopSpeakingInternal() }
    }

    private fun stopSpeakingInternal() {
        pendingUtteranceCallback = null
        activeSpeakJob?.cancel()
        activeSpeakJob = null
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
            .setBufferSizeInBytes(max(minBuf * 2, 16384))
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
        val sr = TTS_SAMPLE_RATE
        val noteSamples = (sr * 0.075).toInt()
        val totalSamples = noteSamples * 2
        val pcm = ByteArray(totalSamples * 2)
        for (i in 0 until totalSamples) {
            val inSecond = i >= noteSamples
            val localIdx = if (inSecond) i - noteSamples else i
            val freq = if (inSecond) 784.0 else 523.25
            val t = localIdx.toDouble() / sr
            val progress = localIdx.toDouble() / noteSamples
            val env = sin(PI * progress).coerceIn(0.0, 1.0)
            val sample = (sin(2.0 * PI * freq * t) * env * 0.35 * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i * 2] = (sample and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sample ushr 8) and 0xFF).toByte()
        }
        return pcm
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
                if (useVadWakeFallback) {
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
        val lower = raw.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return false to null

        val wakeTokens = listOf(
            "ও জার্ভিস",
            "হেই জার্ভিস",
            "হে জার্ভিস",
            "হ্যালো জার্ভিস",
            "হাই জার্ভিস",
            "এই জার্ভিস",
            "জার্ভিস",
            "জারভিস",
            "জার্বিস",
            "জারবিস",
            "জার্ভিচ",
            "জারভিচ",
            "জার্ভিশ",
            "জারভীস",
            "যার বিষ",
            "জার বিষ",
            "যার ভিস",
            "যার বিস",
            "যার বিশ",
            "যারভিস",
            "যারবিস",
            "দারভিস",
            "চারভিস",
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
            "javis",
            "jarbis",
            "garvis",
            "charvis",
            "jervis",
            "yarvis",
            "zarvis",
            "service"
        )
        for (token in wakeTokens) {
            val idx = lower.indexOf(token)
            if (idx >= 0) {
                val remainder = raw.substring(idx + token.length)
                    .trim()
                    .trimStart(',', '।', '.', ':', '-', ' ')
                    .trim()
                return true to remainder.ifBlank { null }
            }
        }
        return false to null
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
                        if (peakRmsInSession > 0.42f) {
                            consecutiveSrFailures++
                        }
                        if (consecutiveSrFailures >= 2 && isNetworkAvailable()) {
                            Log.w(TAG, "SpeechRecognizer missed loud speech; switching wake-word to AudioRecord VAD fallback.")
                            useVadWakeFallback = true
                            scheduleWakeRestart(delayMs = 200L, recreate = false)
                        } else {
                            scheduleWakeRestart(delayMs = 300L, recreate = false)
                        }
                    }
                    else -> {
                        consecutiveSrFailures++
                        if (consecutiveSrFailures >= 2 && isNetworkAvailable()) {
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

        fun isFemaleVoice(voiceName: String): Boolean {
            return FEMALE_VOICES.any { it.equals(voiceName.trim(), ignoreCase = true) }
        }
    }
}

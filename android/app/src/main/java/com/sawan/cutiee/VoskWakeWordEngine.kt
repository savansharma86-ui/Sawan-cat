package com.sawan.cutiee

import android.content.Context
import android.content.res.AssetManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Genuine on-device offline wake-word & Hindi speech engine backed by Vosk.
 * Runs 100% locally via AudioRecord (16 kHz PCM) with zero internet dependency.
 */
class VoskWakeWordEngine(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onFinalText: (String) -> Unit,
    private val onReady: () -> Unit,
    private val onModelMissing: (String) -> Unit,
    private val onError: (String) -> Unit
) : RecognitionListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile
    private var model: Model? = null

    @Volatile
    private var speechService: SpeechService? = null

    @Volatile
    private var isListening = false

    @Volatile
    private var isPaused = false

    @Volatile
    private var released = false

    companion object {
        private const val TAG = "VoskWakeWordEngine"
        private const val SAMPLE_RATE = 16000.0f
        private const val ASSET_MODEL_DIR = "model-hi"
        private const val TARGET_MODEL_DIR = "vosk-model-hi"
        private const val NESTED_ARCHIVE_NAME = "vosk-model-small-hi-0.22"
    }

    suspend fun initializeModel() = withContext(Dispatchers.IO) {
        if (released) return@withContext
        try {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
        } catch (_: Throwable) {
            // Native log level configuration is optional.
        }

        // 1. Check external app files directory (allows sideloading without bloating APK)
        val externalRoot = File(context.getExternalFilesDir(null), ASSET_MODEL_DIR)
        val resolvedExternal = resolveValidModelDir(externalRoot)
        if (resolvedExternal != null) {
            loadModelFromDirectory(resolvedExternal)
            return@withContext
        }

        // 2. Check internal files directory (already copied/unpacked)
        val internalRoot = File(context.filesDir, TARGET_MODEL_DIR)
        val resolvedInternal = resolveValidModelDir(internalRoot)
        if (resolvedInternal != null) {
            loadModelFromDirectory(resolvedInternal)
            return@withContext
        }

        // 3. Check bundled assets/model-hi/ (supports either flat or one nested subfolder)
        val assetPath = resolveAssetModelPath()
        if (assetPath == null) {
            postMain {
                onModelMissing(
                    "Offline Hindi model (vosk-model-small-hi-0.22) abhi add nahi hai. " +
                        "app/src/main/assets/model-hi/ mein extract karke APK build karo."
                )
            }
            return@withContext
        }

        val assetChildren = try {
            context.assets.list(assetPath)?.toList().orEmpty()
        } catch (_: IOException) {
            emptyList()
        }

        // Official StorageService.unpack requires a 'uuid' file inside the asset folder.
        if (assetChildren.contains("uuid")) {
            mainHandler.post {
                if (released) return@post
                StorageService.unpack(
                    context,
                    assetPath,
                    TARGET_MODEL_DIR,
                    { unpackedModel: Model? ->
                        if (released || unpackedModel == null) {
                            unpackedModel?.close()
                            return@unpack
                        }
                        synchronized(lock) {
                            model?.close()
                            model = unpackedModel
                        }
                        Log.i(TAG, "Vosk Hindi model unpacked and ready from $assetPath")
                        onReady()
                    },
                    { exception: IOException ->
                        Log.e(TAG, "StorageService.unpack failed", exception)
                        onError("Vosk model unpack failed: ${exception.message}")
                    }
                )
            }
        } else {
            // Recursive copy fallback if developer extracted the zip without running genUUID
            try {
                copyAssetFolder(context.assets, assetPath, internalRoot)
                val validDir = resolveValidModelDir(internalRoot)
                if (validDir != null) {
                    loadModelFromDirectory(validDir)
                } else {
                    postMain {
                        onModelMissing("assets/$assetPath mila, par am/conf/graph folders adhure hain.")
                    }
                }
            } catch (e: IOException) {
                Log.e(TAG, "Asset copy failed", e)
                postMain { onError("Offline model copy fail hua: ${e.message}") }
            }
        }
    }

    private fun resolveValidModelDir(dir: File): File? {
        if (!dir.exists() || !dir.isDirectory) return null
        if (looksLikeVoskModel(dir)) return dir
        val nested = File(dir, NESTED_ARCHIVE_NAME)
        if (looksLikeVoskModel(nested)) return nested
        return null
    }

    private fun resolveAssetModelPath(): String? {
        val candidates = listOf(ASSET_MODEL_DIR, "$ASSET_MODEL_DIR/$NESTED_ARCHIVE_NAME")
        for (path in candidates) {
            val children = try {
                context.assets.list(path)?.toSet().orEmpty()
            } catch (_: IOException) {
                emptySet()
            }
            if (children.contains("am") && children.contains("conf") && children.contains("graph")) {
                return path
            }
        }
        return null
    }

    private fun loadModelFromDirectory(dir: File) {
        if (released) return
        try {
            val loaded = Model(dir.absolutePath)
            synchronized(lock) {
                if (released) {
                    loaded.close()
                    return
                }
                model?.close()
                model = loaded
            }
            Log.i(TAG, "Loaded Vosk model from ${dir.absolutePath}")
            postMain { onReady() }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load Vosk model from ${dir.absolutePath}", e)
            postMain { onError("Model load error: ${e.message}") }
        }
    }

    private fun looksLikeVoskModel(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        return File(dir, "am").exists() && File(dir, "conf").exists() && File(dir, "graph").exists()
    }

    private fun copyAssetFolder(assets: AssetManager, srcPath: String, destDir: File) {
        val children = assets.list(srcPath) ?: return
        if (children.isEmpty()) {
            destDir.parentFile?.mkdirs()
            assets.open(srcPath).use { input ->
                FileOutputStream(destDir).use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            if (!destDir.exists()) destDir.mkdirs()
            for (child in children) {
                copyAssetFolder(assets, "$srcPath/$child", File(destDir, child))
            }
        }
    }

    fun startListening() = synchronized(lock) {
        if (released) return
        val activeModel = model ?: return
        if (isListening && !isPaused) return

        val existing = speechService
        if (isPaused && existing != null) {
            try {
                existing.setPause(false)
                isPaused = false
                return
            } catch (_: Exception) {
                // Fall through to recreate service safely
            }
        }

        try {
            stopListeningLocked()
            val recognizer = Recognizer(activeModel, SAMPLE_RATE)
            speechService = SpeechService(recognizer, SAMPLE_RATE).also { service ->
                service.startListening(this)
            }
            isListening = true
            isPaused = false
            Log.i(TAG, "Started continuous offline microphone listening")
        } catch (e: IOException) {
            Log.e(TAG, "Failed to open microphone for Vosk", e)
            postMain { onError("Microphone open nahi ho paaya: ${e.message}") }
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing RECORD_AUDIO permission", e)
            postMain { onError("RECORD_AUDIO permission missing hai.") }
        }
    }

    fun setPaused(pause: Boolean) = synchronized(lock) {
        if (released) return
        val service = speechService ?: return
        try {
            isPaused = pause
            service.setPause(pause)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to toggle pause state: ${e.message}")
        }
    }

    fun stopListening() = synchronized(lock) {
        stopListeningLocked()
    }

    private fun stopListeningLocked() {
        isListening = false
        isPaused = false
        val service = speechService
        speechService = null
        try {
            service?.stop()
            service?.shutdown()
        } catch (_: Exception) {
            // Safe ignore during teardown
        }
    }

    fun release() = synchronized(lock) {
        released = true
        stopListeningLocked()
        val activeModel = model
        model = null
        try {
            activeModel?.close()
        } catch (_: Exception) {
        }
    }

    @Volatile
    private var lastPartialText = ""

    override fun onPartialResult(hypothesis: String?) {
        val text = extractField(hypothesis, "partial")
        if (text.isNotBlank() && text != lastPartialText) {
            lastPartialText = text
            postMain { onPartialText(text) }
        }
    }

    override fun onResult(hypothesis: String?) {
        lastPartialText = ""
        val text = extractField(hypothesis, "text")
        if (text.isNotBlank()) postMain { onFinalText(text) }
    }

    override fun onFinalResult(hypothesis: String?) {
        lastPartialText = ""
        val text = extractField(hypothesis, "text")
        if (text.isNotBlank()) postMain { onFinalText(text) }
    }

    override fun onError(exception: Exception?) {
        lastPartialText = ""
        val message = exception?.message ?: "Unknown recognition error"
        Log.e(TAG, "Vosk recognition error: $message", exception)
        postMain { onError("Offline recognizer error: $message") }
    }

    override fun onTimeout() {
        lastPartialText = ""
        Log.w(TAG, "Vosk recognizer timed out; listener stays active")
    }

    private fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun extractField(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        return try {
            JSONObject(json).optString(key, "").trim()
        } catch (_: Exception) {
            ""
        }
    }
}

package com.example.myapplication

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.myapplication.chat.AndroidHandPreferenceDetector
import com.example.myapplication.chat.AndroidMessageStore
import com.example.myapplication.chat.PendingImage
import com.example.myapplication.chat.VoiceRecorder
import com.example.myapplication.chat.createAndroidChatEngine
import com.example.myapplication.chat.createAndroidImageGenerationEngine
import com.example.myapplication.chat.createAndroidSpeechAsrEngine
import com.example.myapplication.chat.createAndroidWebSearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var textToSpeech: TextToSpeech? = null
    private var isTextToSpeechReady = false
    private val mainScope = MainScope()
    private val imageDownloadClient = OkHttpClient.Builder()
        .connectTimeout(20_000, TimeUnit.MILLISECONDS)
        .readTimeout(60_000, TimeUnit.MILLISECONDS)
        .build()
    private val voiceRecorder by lazy { VoiceRecorder(this) }
    private val speechAsrEngine by lazy { createAndroidSpeechAsrEngine() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        textToSpeech = TextToSpeech(this, this)
        val chatEngine = createAndroidChatEngine()
        val imageGenerationEngine = createAndroidImageGenerationEngine()
        val webSearchEngine = createAndroidWebSearchEngine()
        val messageStore = AndroidMessageStore(this)
        val handPreferenceDetector = AndroidHandPreferenceDetector(this)
        setContent {
            val pickImage = rememberImagePicker()
            val voiceInputToggle = rememberVoiceInputToggle()
            ChatApp(
                chatEngine = chatEngine,
                imageGenerationEngine = imageGenerationEngine,
                webSearchEngine = webSearchEngine,
                messageStore = messageStore,
                handPreferenceDetector = handPreferenceDetector,
                onCopyText = ::copyText,
                onSpeakText = ::speakText,
                onHandPreferenceSelected = handPreferenceDetector::saveManualPreference,
                onPickImage = pickImage,
                onSaveImage = ::saveImageToGallery,
                onVoiceInputToggle = voiceInputToggle,
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun rememberImagePicker(): (((PendingImage?) -> Unit) -> Unit) {
        var onImageSelected by remember { mutableStateOf<(PendingImage?) -> Unit>({}) }
        val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent(),
        ) { uri: Uri? ->
            onImageSelected(uri?.toPendingImage())
        }
        return { callback ->
            onImageSelected = callback
            launcher.launch("image/*")
        }
    }

    private fun Uri.toPendingImage(): PendingImage? {
        val mimeType = contentResolver.getType(this) ?: "image/jpeg"
        val bytes = contentResolver.openInputStream(this)?.use { input ->
            input.readBytes()
        } ?: return null
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return PendingImage(
            uri = toString(),
            dataUrl = "data:$mimeType;base64,$base64",
        )
    }

    @androidx.compose.runtime.Composable
    private fun rememberVoiceInputToggle(): (Boolean, (String?) -> Unit) -> Unit {
        var pendingStartCallback by remember { mutableStateOf<((String?) -> Unit)?>(null) }
        val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission(),
        ) { granted ->
            val callback = pendingStartCallback
            pendingStartCallback = null
            if (granted) {
                startVoiceRecording(callback)
            } else {
                Toast.makeText(this, "未授予录音权限，无法语音输入", Toast.LENGTH_SHORT).show()
                callback?.invoke(null)
            }
        }
        return { shouldStart, callback ->
            if (shouldStart) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    startVoiceRecording(callback)
                } else {
                    pendingStartCallback = callback
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            } else {
                stopVoiceRecordingAndRecognize(callback)
            }
        }
    }

    private fun startVoiceRecording(callback: ((String?) -> Unit)?) {
        val result = voiceRecorder.start()
        if (result.isFailure) {
            Toast.makeText(this, "录音启动失败", Toast.LENGTH_SHORT).show()
            callback?.invoke(null)
        } else {
            Toast.makeText(this, "正在录音，再次点击停止", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopVoiceRecordingAndRecognize(callback: (String?) -> Unit) {
        val fileResult = voiceRecorder.stop()
        if (fileResult.isFailure) {
            Toast.makeText(this, "录音结束失败", Toast.LENGTH_SHORT).show()
            callback(null)
            return
        }
        Toast.makeText(this, "正在识别语音", Toast.LENGTH_SHORT).show()
        mainScope.launch {
            val text = speechAsrEngine.recognize(fileResult.getOrThrow())
                .onFailure {
                    Toast.makeText(this@MainActivity, it.message ?: "语音识别失败", Toast.LENGTH_SHORT).show()
                }
                .getOrNull()
            callback(text)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTextToSpeechReady = true
            textToSpeech?.language = Locale.CHINESE
        }
    }

    private fun copyText(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("AI message", text))
    }

    private fun speakText(text: String) {
        if (!isTextToSpeechReady || text.isBlank()) {
            return
        }
        textToSpeech?.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "assistant-${System.currentTimeMillis()}",
        )
    }

    private fun saveImageToGallery(source: String) {
        mainScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val imageData = readImageData(source)
                    val resolver = contentResolver
                    val extension = if (imageData.mimeType == "image/png") "png" else "jpg"
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "doubao_${System.currentTimeMillis()}.$extension")
                        put(MediaStore.Images.Media.MIME_TYPE, imageData.mimeType)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                    }
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("无法创建图片文件")
                    resolver.openOutputStream(uri)?.use { output ->
                        output.write(imageData.bytes)
                    } ?: error("无法写入图片文件")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    }
                }
            }
            Toast.makeText(
                this@MainActivity,
                if (result.isSuccess) "图片已保存到本地" else "图片保存失败",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun readImageData(source: String): ImageData {
        if (source.startsWith("data:", ignoreCase = true)) {
            val header = source.substringBefore(',')
            val mimeType = header.substringAfter("data:", "image/jpeg").substringBefore(';')
            val base64 = source.substringAfter(',', "")
            return ImageData(Base64.decode(base64, Base64.DEFAULT), mimeType.ifBlank { "image/jpeg" })
        }
        if (source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true)) {
            val request = Request.Builder()
                .url(source)
                .build()
            imageDownloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Image download failed: HTTP ${response.code}")
                }
                val mimeType = response.header("Content-Type")
                    ?.substringBefore(';')
                    ?.takeIf { it.startsWith("image/") }
                    ?: "image/jpeg"
                return ImageData(response.body.bytes(), mimeType)
            }
        }
        val uri = Uri.parse(source)
        val mimeType = contentResolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("无法读取图片")
        return ImageData(bytes, mimeType)
    }

    private data class ImageData(
        val bytes: ByteArray,
        val mimeType: String,
    )

    override fun onDestroy() {
        voiceRecorder.cancel()
        mainScope.cancel()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }
}

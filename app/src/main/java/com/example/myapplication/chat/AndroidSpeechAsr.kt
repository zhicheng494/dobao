package com.example.myapplication.chat

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import com.example.myapplication.BuildConfig
import java.io.File
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private val ASR_JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val ASR_HTTP_CLIENT = OkHttpClient()

fun createAndroidSpeechAsrEngine(): SpeechAsrEngine {
    val submitUrl = BuildConfig.SPEECH_ASR_SUBMIT_URL.trim()
        .ifBlank { DEFAULT_SUBMIT_URL }
    val queryUrl = BuildConfig.SPEECH_ASR_QUERY_URL.trim()
        .ifBlank { DEFAULT_QUERY_URL }
    val appKey = BuildConfig.SPEECH_ASR_APP_KEY.trim()
    val accessKey = BuildConfig.SPEECH_ASR_ACCESS_KEY.trim()
    val resourceId = BuildConfig.SPEECH_ASR_RESOURCE_ID.trim()
        .ifBlank { DEFAULT_RESOURCE_ID }
    val uid = BuildConfig.SPEECH_ASR_UID.trim()
        .ifBlank { DEFAULT_UID }
    return if (appKey.isBlank() || accessKey.isBlank()) {
        DisabledSpeechAsrEngine
    } else {
        VolcengineSpeechAsrEngine(
            submitUrl = submitUrl,
            queryUrl = queryUrl,
            appKey = appKey,
            accessKey = accessKey,
            resourceId = resourceId,
            uid = uid,
        )
    }
}

interface SpeechAsrEngine {
    suspend fun recognize(file: File): Result<String>
}

object DisabledSpeechAsrEngine : SpeechAsrEngine {
    override suspend fun recognize(file: File): Result<String> {
        return Result.failure(
            IllegalStateException("语音识别未配置，请先在 local.properties 配置 speech.asr.*"),
        )
    }
}

class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun start(): Result<Unit> {
        if (recorder != null) {
            return Result.success(Unit)
        }
        return runCatching {
            val file = File(context.cacheDir, "voice-input-${System.currentTimeMillis()}.m4a")
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16_000)
                setAudioChannels(1)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            outputFile = file
        }
    }

    fun stop(): Result<File> {
        val mediaRecorder = recorder ?: return Result.failure(IllegalStateException("录音尚未开始"))
        val file = outputFile ?: return Result.failure(IllegalStateException("录音文件不存在"))
        return runCatching {
            try {
                mediaRecorder.stop()
            } finally {
                mediaRecorder.release()
                recorder = null
                outputFile = null
            }
            file
        }
    }

    fun cancel() {
        recorder?.runCatching {
            stop()
            release()
        }
        recorder = null
        outputFile = null
    }
}

private class VolcengineSpeechAsrEngine(
    private val submitUrl: String,
    private val queryUrl: String,
    private val appKey: String,
    private val accessKey: String,
    private val resourceId: String,
    private val uid: String,
) : SpeechAsrEngine {
    override suspend fun recognize(file: File): Result<String> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val requestId = UUID.randomUUID().toString()
                val submitResponse = postJson(
                    url = submitUrl,
                    requestId = requestId,
                    body = buildSubmitBody(file),
                )
                val taskId = submitResponse.taskId.ifBlank { requestId }
                repeat(MAX_QUERY_COUNT) {
                    val queryResponse = postJson(
                        url = queryUrl,
                        requestId = taskId,
                        body = buildQueryBody(taskId),
                    )
                    val text = queryResponse.body.extractRecognizedText()
                    if (text.isNotBlank()) {
                        return@runCatching text
                    }
                    val status = queryResponse.body.extractStatus()
                    if (status.contains("fail", ignoreCase = true) || status.contains("error", ignoreCase = true)) {
                        error("语音识别失败：${queryResponse.body.toString().take(160)}")
                    }
                    delay(QUERY_INTERVAL_MILLIS)
                }
                error("语音识别超时，请稍后重试")
            }.also {
                file.runCatching { delete() }
            }
        }
    }

    private fun buildSubmitBody(file: File): JSONObject {
        val audioBase64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
        return JSONObject()
            .put("user", JSONObject().put("uid", uid))
            .put(
                "audio",
                JSONObject()
                    .put("data", audioBase64)
                    .put("format", "m4a")
                    .put("codec", "aac")
                    .put("rate", 16_000)
                    .put("bits", 16)
                    .put("channel", 1),
            )
            .put(
                "request",
                JSONObject()
                    .put("model_name", "bigmodel")
                    .put("enable_itn", true)
                    .put("enable_punc", true)
                    .put("enable_ddc", false),
            )
    }

    private fun buildQueryBody(taskId: String): JSONObject {
        return JSONObject()
            .put("id", taskId)
            .put("task_id", taskId)
            .put("request_id", taskId)
    }

    private fun postJson(url: String, requestId: String, body: JSONObject): AsrHttpResponse {
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(ASR_JSON_MEDIA_TYPE))
            .header("X-Api-App-Key", appKey)
            .header("X-Api-Access-Key", accessKey)
            .header("X-Api-Resource-Id", resourceId)
            .header("X-Api-Request-Id", requestId)
            .build()
        val httpResponse = ASR_HTTP_CLIENT.newBuilder()
            .connectTimeout(20_000, TimeUnit.MILLISECONDS)
            .readTimeout(30_000, TimeUnit.MILLISECONDS)
            .build()
            .newCall(request)
            .execute()
            .use { response ->
                AsrTextResponse(
                    statusCode = response.code,
                    body = response.body.string(),
                    requestId = response.header("X-Api-Request-Id").orEmpty(),
                )
            }
        if (httpResponse.statusCode !in 200..299) {
            error("语音识别 API 请求失败：HTTP ${httpResponse.statusCode} ${httpResponse.body.take(160)}")
        }
        val json = httpResponse.body.trim()
            .takeIf { it.isNotBlank() }
            ?.let { JSONObject(it) }
            ?: JSONObject()
        return AsrHttpResponse(
            body = json,
            taskId = json.firstString("id", "task_id", "taskId", "request_id", "requestId")
                .ifBlank { json.optJSONObject("Response")?.firstString("TaskId", "task_id", "id").orEmpty() }
                .ifBlank { httpResponse.requestId },
        )
    }

    private fun JSONObject.extractRecognizedText(): String {
        firstString("text", "Text", "result_text", "resultText").takeIf { it.isNotBlank() }?.let { return it }
        optJSONObject("result")?.extractRecognizedText()?.takeIf { it.isNotBlank() }?.let { return it }
        optJSONObject("Result")?.extractRecognizedText()?.takeIf { it.isNotBlank() }?.let { return it }
        return listOf("utterances", "Utterances", "results", "Results")
            .firstNotNullOfOrNull { key ->
                optJSONArray(key)?.joinTextFields()
            }
            .orEmpty()
    }

    private fun JSONObject.extractStatus(): String {
        return firstString("status", "Status", "message", "Message", "code", "Code")
            .ifBlank { optJSONObject("Response")?.firstString("Status", "Message", "Code").orEmpty() }
    }

    private fun JSONArray.joinTextFields(): String {
        return buildList {
            for (index in 0 until length()) {
                val item = optJSONObject(index) ?: continue
                item.extractRecognizedText()
                    .takeIf { it.isNotBlank() }
                    ?.let { add(it) }
            }
        }.joinToString(separator = "")
    }

    private fun JSONObject.firstString(vararg keys: String): String {
        return keys.firstNotNullOfOrNull { key ->
            optString(key).trim().takeIf { it.isNotBlank() }
        }.orEmpty()
    }

    private data class AsrHttpResponse(
        val body: JSONObject,
        val taskId: String,
    )

    private data class AsrTextResponse(
        val statusCode: Int,
        val body: String,
        val requestId: String,
    )

    private companion object {
        const val MAX_QUERY_COUNT = 20
        const val QUERY_INTERVAL_MILLIS = 1_500L
    }
}

private const val DEFAULT_SUBMIT_URL = "https://openspeech.bytedance.com/api/v3/auc/bigmodel/submit"
private const val DEFAULT_QUERY_URL = "https://openspeech.bytedance.com/api/v3/auc/bigmodel/query"
private const val DEFAULT_RESOURCE_ID = "volc.bigasr.auc"
private const val DEFAULT_UID = "android-user"

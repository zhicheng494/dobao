package com.example.myapplication.chat

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AndroidHandPreferenceDetector(context: Context) : HandPreferenceDetector {
    private val appContext = context.applicationContext
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val classifier = OperatingHandTfliteClassifier(appContext)

    override suspend fun detect(): HandPreference {
        val stored = preferences.getString(KEY_HAND_PREFERENCE, null)
        return stored.toHandPreference()
    }

    override fun recordTouch(sample: HandTouchSample): HandPreference {
        if (preferences.getString(KEY_HAND_PREFERENCE, null).toHandPreference() != HandPreference.UNKNOWN) {
            return HandPreference.UNKNOWN
        }
        return classifier.classify(sample)
    }

    fun saveManualPreference(handPreference: HandPreference) {
        preferences.edit()
            .putString(KEY_HAND_PREFERENCE, handPreference.name)
            .apply()
    }

    private fun String?.toHandPreference(): HandPreference {
        return HandPreference.entries.firstOrNull { it.name == this } ?: HandPreference.UNKNOWN
    }

    private companion object {
        const val PREFERENCES_NAME = "hand_preference"
        const val KEY_HAND_PREFERENCE = "selected_hand_preference"
    }
}

private class OperatingHandTfliteClassifier(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val samples = ArrayDeque<ModelSample>(MODEL_POINT_COUNT)
    private var lastTouchTimeMillis: Long? = null
    private val interpreter: Interpreter? = runCatching {
        Interpreter(loadModel(context))
    }.getOrNull()

    fun classify(sample: HandTouchSample): HandPreference {
        val interpreter = interpreter ?: return HandPreference.UNKNOWN
        val now = System.currentTimeMillis()
        val deltaTime = (lastTouchTimeMillis?.let { now - it } ?: 0L).toFloat()
        lastTouchTimeMillis = now

        samples += ModelSample(
            x = sample.x,
            y = sample.y,
            width = sample.width,
            height = sample.height,
            density = density,
            deltaTime = deltaTime,
        )
        while (samples.size > MODEL_POINT_COUNT) {
            samples.removeFirst()
        }
        if (samples.size < MODEL_POINT_COUNT) {
            return HandPreference.UNKNOWN
        }

        val input = Array(1) { Array(MODEL_POINT_COUNT) { FloatArray(MODEL_FEATURE_COUNT) } }
        samples.forEachIndexed { index, modelSample ->
            input[0][index][0] = modelSample.x
            input[0][index][1] = modelSample.y
            input[0][index][2] = modelSample.width
            input[0][index][3] = modelSample.height
            input[0][index][4] = modelSample.density
            input[0][index][5] = modelSample.deltaTime
        }

        val output = Array(1) { FloatArray(1) }
        return runCatching {
            interpreter.run(input, output)
            val rightHandScore = output[0][0]
            when {
                rightHandScore >= RIGHT_HAND_THRESHOLD -> HandPreference.RIGHT
                rightHandScore <= LEFT_HAND_THRESHOLD -> HandPreference.LEFT
                else -> HandPreference.UNKNOWN
            }
        }.getOrDefault(HandPreference.UNKNOWN)
    }

    private fun loadModel(context: Context): ByteBuffer {
        val bytes = context.assets.open(MODEL_FILE).use { input ->
            input.readBytes()
        }
        return ByteBuffer.allocateDirect(bytes.size)
            .order(ByteOrder.nativeOrder())
            .apply {
                put(bytes)
                rewind()
            }
    }

    private data class ModelSample(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val density: Float,
        val deltaTime: Float,
    )

    private companion object {
        const val MODEL_FILE = "mymodel.tflite"
        const val MODEL_POINT_COUNT = 9
        const val MODEL_FEATURE_COUNT = 6
        const val LEFT_HAND_THRESHOLD = 0.45f
        const val RIGHT_HAND_THRESHOLD = 0.55f
    }
}

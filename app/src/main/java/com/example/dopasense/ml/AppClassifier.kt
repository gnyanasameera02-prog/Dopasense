package com.example.dopasense.ml

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel

data class ModelAssets(
    val word_index: Map<String, Double>,
    val labels: Map<String, String>,
    val max_len: Int
)

class AppClassifier(context: Context) {
    private var interpreter: Interpreter? = null
    private var assets: ModelAssets? = null

    init {
        try {
            Log.d("AppClassifier", "Attempting to load model...")

            // 1. Try to load TFLite Model
            val assetFd = context.assets.openFd("dopasense_model.tflite")
            val inputStream = FileInputStream(assetFd.fileDescriptor)
            val fileChannel = inputStream.channel
            val startOffset = assetFd.startOffset
            val declaredLength = assetFd.declaredLength
            val modelBuffer = fileChannel.map(FileChannel.MapMode.READ_ONLY, startOffset, declaredLength)
            interpreter = Interpreter(modelBuffer)

            // 2. Try to load JSON
            val jsonString = context.assets.open("model_assets.json").bufferedReader().use { it.readText() }
            val type = object : TypeToken<ModelAssets>() {}.type
            assets = Gson().fromJson(jsonString, type)

            Log.d("AppClassifier", "SUCCESS: Model and Assets loaded!")

        } catch (e: Exception) {
            Log.e("AppClassifier", "CRITICAL ERROR loading model: ${e.message}")
            e.printStackTrace()
        }
    }

    fun classify(text: String): String {
        // 1. Better defaults: If things are missing, it's Unknown, not a Utility.
        val safeAssets = assets ?: return "Unknown"
        val safeInterpreter = interpreter ?: return "Unknown"

        try {
            val t = text.lowercase()
            val words = t.replace(Regex("[^a-z ]"), "").split(" ")

            // Note: If Logcat shows a Float/Int cast error, change FloatArray to IntArray and 0f to 0!
            val sequence = FloatArray(safeAssets.max_len) { 0f }
            val VOCAB_LIMIT = 2000

            var hasKnownWord = false

            for (i in words.indices) {
                if (i >= safeAssets.max_len) break
                val rawIndex = safeAssets.word_index[words[i]]

                // 2. Safely check if the word actually exists in our trained dictionary
                if (rawIndex != null && rawIndex < VOCAB_LIMIT) {
                    sequence[i] = rawIndex.toFloat()
                    hasKnownWord = true
                } else {
                    sequence[i] = 0f // Unknown token
                }
            }

            // 3. If the model doesn't know ANY words in the app name, don't force it to guess!
            if (!hasKnownWord) {
                return "Unknown"
            }

            val input = arrayOf(sequence)
            val output = Array(1) { FloatArray(safeAssets.labels.size) }
            safeInterpreter.run(input, output)

            // 4. Find the highest score AND the actual confidence percentage
            var maxIndex = 0
            var maxConfidence = 0f

            for (i in output[0].indices) {
                if (output[0][i] > maxConfidence) {
                    maxConfidence = output[0][i]
                    maxIndex = i
                }
            }

            // 5. The Confidence Threshold: Must be at least 50% sure!
            if (maxConfidence < 0.50f) {
                Log.d("AppClassifier", "Low confidence (${maxConfidence * 100}%) for '$text'. Defaulting to Unknown.")
                return "Unknown"
            }

            val mlCategory = safeAssets.labels[maxIndex.toString()] ?: "Unknown"

            return when (mlCategory) {
                "Social Media" -> "Social"
                "Game" -> "Gaming"
                else -> mlCategory
            }
        } catch (e: Exception) {
            // 6. We log the EXACT error so we know if TFLite is silently failing
            Log.e("AppClassifier", "TFLite Inference Crash for '$text': ${e.message}")
            return "Unknown"
        }
    }
}
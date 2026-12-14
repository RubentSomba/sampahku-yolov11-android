package com.example.sampahku

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min

class YoloDetector(context: Context) {

    data class DetectionResult(
        val box: RectF,
        val classIndex: Int,
        val label: String,
        val confidence: Float
    )

    private val interpreter: Interpreter
    private val labels: List<String>

    private val inputWidth: Int
    private val inputHeight: Int
    private val isBchw: Boolean

    private val outputNumChannels: Int
    private val outputNumBoxes: Int
    private val isOutputChannelsFirst: Boolean

    private val inputBuffer: ByteBuffer
    private val outputBuffer: ByteBuffer
    private val intValues: IntArray
    private val outputArray: FloatArray

    init {
        labels = context.assets.open(LABELS_PATH).bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }

        val options = Interpreter.Options().apply {
            numThreads = 4
        }
        interpreter = Interpreter(loadModelBuffer(context, MODEL_PATH), options)

        val inputShape = interpreter.getInputTensor(0).shape()
        if (inputShape.size == 4 && inputShape[1] == 3) {
            isBchw = true
            inputHeight = inputShape[2]
            inputWidth = inputShape[3]
        } else if (inputShape.size == 4 && inputShape[3] == 3) {
            isBchw = false
            inputHeight = inputShape[1]
            inputWidth = inputShape[2]
        } else {
            throw IllegalArgumentException("Unsupported input tensor shape: ${inputShape.contentToString()}")
        }

        val outputShape = interpreter.getOutputTensor(0).shape()
        if (outputShape.size != 3) {
            throw IllegalArgumentException("Unsupported output tensor shape: ${outputShape.contentToString()}")
        }
        // Expected [1, 7, 8400] (channels-first), with fallback [1, 8400, 7]
        if (outputShape[1] <= outputShape[2]) {
            isOutputChannelsFirst = true
            outputNumChannels = outputShape[1]
            outputNumBoxes = outputShape[2]
        } else {
            isOutputChannelsFirst = false
            outputNumBoxes = outputShape[1]
            outputNumChannels = outputShape[2]
        }

        val inputFloats = 3 * inputHeight * inputWidth
        inputBuffer = ByteBuffer.allocateDirect(4 * inputFloats).order(ByteOrder.nativeOrder())
        intValues = IntArray(inputWidth * inputHeight)

        val outputFloats = outputNumChannels * outputNumBoxes
        outputBuffer = ByteBuffer.allocateDirect(4 * outputFloats).order(ByteOrder.nativeOrder())
        outputArray = FloatArray(outputFloats)
    }

    fun detect(bitmap: Bitmap): List<DetectionResult> {
        val resized = if (bitmap.width == inputWidth && bitmap.height == inputHeight) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, inputWidth, inputHeight, true)
        }

        fillInputBuffer(resized)
        if (resized !== bitmap) {
            resized.recycle()
        }

        outputBuffer.rewind()
        interpreter.run(inputBuffer, outputBuffer)
        outputBuffer.rewind()
        outputBuffer.asFloatBuffer().get(outputArray)

        val numClasses = min(labels.size, outputNumChannels - 4)
        if (numClasses <= 0) return emptyList()

        val candidates = ArrayList<DetectionResult>()
        for (i in 0 until outputNumBoxes) {
            val cx: Float
            val cy: Float
            val w: Float
            val h: Float
            var bestClass = -1
            var bestScore = 0f
            var bestAdjScore = -Float.MAX_VALUE

            if (isOutputChannelsFirst) {
                cx = outputArray[i]
                cy = outputArray[outputNumBoxes + i]
                w = outputArray[2 * outputNumBoxes + i]
                h = outputArray[3 * outputNumBoxes + i]
                for (c in 0 until numClasses) {
                    val score = outputArray[(4 + c) * outputNumBoxes + i]
                    val adjScore = score - classBias(c)
                    if (adjScore > bestAdjScore) {
                        bestAdjScore = adjScore
                        bestScore = score
                        bestClass = c
                    }
                }
            } else {
                val base = i * outputNumChannels
                cx = outputArray[base]
                cy = outputArray[base + 1]
                w = outputArray[base + 2]
                h = outputArray[base + 3]
                for (c in 0 until numClasses) {
                    val score = outputArray[base + 4 + c]
                    val adjScore = score - classBias(c)
                    if (adjScore > bestAdjScore) {
                        bestAdjScore = adjScore
                        bestScore = score
                        bestClass = c
                    }
                }
            }

            val threshold = when (bestClass) {
                0 -> 0.45f // Paper
                1 -> 0.18f // Plastic
                2 -> 0.30f // Wet Waste
                else -> CONFIDENCE_THRESHOLD
            }
            if (bestClass >= 0 && bestScore >= threshold) {
                // Support both normalized [0..1] and pixel [0..inputSize] box coordinates
                val isPixelSpace = cx > 1.5f || cy > 1.5f || w > 1.5f || h > 1.5f
                val normCx = if (isPixelSpace) cx / inputWidth else cx
                val normCy = if (isPixelSpace) cy / inputHeight else cy
                val normW = if (isPixelSpace) w / inputWidth else w
                val normH = if (isPixelSpace) h / inputHeight else h

                val left = (normCx - normW / 2f).coerceIn(0f, 1f)
                val top = (normCy - normH / 2f).coerceIn(0f, 1f)
                val right = (normCx + normW / 2f).coerceIn(0f, 1f)
                val bottom = (normCy + normH / 2f).coerceIn(0f, 1f)

                if (right > left && bottom > top) {
                    candidates.add(
                        DetectionResult(
                            box = RectF(left, top, right, bottom),
                            classIndex = bestClass,
                            label = labels[bestClass],
                            confidence = bestScore
                        )
                    )
                }
            }
        }

        return applyNms(candidates)
    }

    /**
     * The model is biased toward class 0 (Paper): measured live via Logcat, even with NO
     * waste object in frame it still scores ~0.20-0.23 for Paper while Plastic/Wet Waste sit
     * near 0.00-0.02. That bias comes from the training data/model itself (likely an
     * imbalanced dataset), not from this decoding code. Until the model is retrained on a
     * more balanced dataset, we subtract each class's baseline "noise floor" before comparing
     * classes, so a real Plastic/Wet Waste object actually gets a fair chance to win the
     * argmax instead of losing to Paper's inflated baseline every time. The absolute
     * per-class CONFIDENCE threshold below (applied to the raw, un-adjusted score) still
     * decides whether anything is reported at all.
     */
    private fun classBias(classIndex: Int): Float = when (classIndex) {
        0 -> 0.20f // Paper
        1 -> 0.02f // Plastic
        2 -> 0.01f // Wet Waste
        else -> 0f
    }

    private fun fillInputBuffer(bitmap: Bitmap) {
        bitmap.getPixels(intValues, 0, inputWidth, 0, 0, inputWidth, inputHeight)
        inputBuffer.rewind()
        val floatBuffer = inputBuffer.asFloatBuffer()
        val planeSize = inputWidth * inputHeight

        if (isBchw) {
            for (i in 0 until planeSize) {
                val pixel = intValues[i]
                floatBuffer.put(i, ((pixel shr 16) and 0xFF) / 255f)
                floatBuffer.put(planeSize + i, ((pixel shr 8) and 0xFF) / 255f)
                floatBuffer.put(2 * planeSize + i, (pixel and 0xFF) / 255f)
            }
        } else {
            var offset = 0
            for (i in 0 until planeSize) {
                val pixel = intValues[i]
                floatBuffer.put(offset++, ((pixel shr 16) and 0xFF) / 255f)
                floatBuffer.put(offset++, ((pixel shr 8) and 0xFF) / 255f)
                floatBuffer.put(offset++, (pixel and 0xFF) / 255f)
            }
        }
    }

    private fun applyNms(detections: List<DetectionResult>): List<DetectionResult> {
        if (detections.isEmpty()) return emptyList()
        val sorted = detections.sortedByDescending { it.confidence }
        val selected = ArrayList<DetectionResult>()
        val suppressed = BooleanArray(sorted.size)

        for (i in sorted.indices) {
            if (suppressed[i]) continue
            val a = sorted[i]
            selected.add(a)
            for (j in (i + 1) until sorted.size) {
                if (!suppressed[j] && calculateIoU(a.box, sorted[j].box) > NMS_IOU_THRESHOLD) {
                    suppressed[j] = true
                }
            }
        }
        return selected
    }

    private fun calculateIoU(a: RectF, b: RectF): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interArea = max(0f, interRight - interLeft) * max(0f, interBottom - interTop)
        if (interArea <= 0f) return 0f

        val areaA = (a.right - a.left) * (a.bottom - a.top)
        val areaB = (b.right - b.left) * (b.bottom - b.top)
        val unionArea = areaA + areaB - interArea
        return if (unionArea > 0f) interArea / unionArea else 0f
    }

    fun close() {
        interpreter.close()
    }

    private fun loadModelBuffer(context: Context, assetPath: String): ByteBuffer {
        return try {
            val fd = context.assets.openFd(assetPath)
            FileInputStream(fd.fileDescriptor).use { input ->
                input.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
        } catch (_: Exception) {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
                put(bytes)
                rewind()
            }
        }
    }

    companion object {
        private const val MODEL_PATH = "model.tflite"
        private const val LABELS_PATH = "labels.txt"
        const val CONFIDENCE_THRESHOLD = 0.30f
        const val NMS_IOU_THRESHOLD = 0.45f
    }
}

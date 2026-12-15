/*
 * This file is part of LiquidBounce (https://github.com/CCBlueX/LiquidBounce)
 *
 * Copyright (c) 2015 - 2026 CCBlueX
 *
 * LiquidBounce is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * LiquidBounce is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LiquidBounce. If not, see <https://www.gnu.org/licenses/>.
 */
package net.ccbluex.liquidbounce.deeplearn.models

import net.ccbluex.liquidbounce.config.gson.publicGson
import net.ccbluex.liquidbounce.config.gson.util.readJson
import net.ccbluex.liquidbounce.config.types.group.ModeValueGroup
import net.ccbluex.liquidbounce.deeplearn.DeepLearningEngine
import net.ccbluex.liquidbounce.deeplearn.translators.FloatArrayInAndOutTranslator
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.math.abs
import kotlin.math.sqrt as kSqrt

/**
 * 2D regression model (yaw/pitch deltas) used by KillAura's AI rotation smoothing.
 *
 * PojavBounceNew (Android): 参考手机适配水影 0.37.1 的实现 ——
 * 在 Android 上使用纯 Java 的岭回归线性模型（无需任何 DJL 原生库）：
 *  - [train] 使用闭式解 (正规方程 + 高斯消元) 拟合线性回归
 *  - [predictFallback] 直接做标准化点积预测
 *  - 训练结果保存为模型目录下的 `android-linear.json`
 */
class TwoDimensionalRegressionModel(
    name: String,
    parent: ModeValueGroup<*>
) : ModelWrapper<FloatArray, FloatArray>(
    name,
    FloatArrayInAndOutTranslator,
    2, // X, Y
    parent
) {

    private data class AndroidLinearModel(
        val means: FloatArray,
        val stds: FloatArray,
        val yawWeights: FloatArray,
        val yawBias: Float,
        val pitchWeights: FloatArray,
        val pitchBias: Float,
    )

    @Volatile
    private var androidLinearModel: AndroidLinearModel? = null

    override fun train(features: FloatArray, labels: FloatArray) {
        if (!DeepLearningEngine.runningOnAndroid) {
            super.train(features, labels)
            return
        }

        require(DeepLearningEngine.isInitialized) { "DeepLearningEngine is not initialized" }
        require(features.isNotEmpty() && labels.isNotEmpty()) { "Features and labels must not be empty" }

        val outputSize = outputs.toInt()
        require(labels.size % outputSize == 0) { "Labels must contain $outputSize values per sample" }
        val sampleCount = labels.size / outputSize
        require(features.size % sampleCount == 0) { "Features must have the same sample count as labels" }
        val inputSize = features.size / sampleCount

        androidLinearModel = fitAndroidLinearModel(features, labels, sampleCount, inputSize)
        setLoaded(false)
    }

    override fun load(path: Path) {
        val fallbackFile = path.resolve(ANDROID_LINEAR_MODEL_FILENAME)
        if (DeepLearningEngine.runningOnAndroid && fallbackFile.exists() && fallbackFile.isRegularFile()) {
            androidLinearModel = fallbackFile.toFile().readJson<AndroidLinearModel>()
            setLoaded(false)
            return
        }

        super.load(path)
    }

    override fun save(path: Path) {
        val model = androidLinearModel
        if (DeepLearningEngine.runningOnAndroid && model != null) {
            path.toFile().mkdirs()
            path.resolve(ANDROID_LINEAR_MODEL_FILENAME).toFile().writeText(publicGson.toJson(model))
            return
        }

        super.save(path)
    }

    override fun close() {
        androidLinearModel = null
        super.close()
    }

    override fun predictFallback(input: FloatArray): FloatArray? {
        val model = androidLinearModel
        if (model != null && input.size >= model.means.size) {
            var yaw = model.yawBias
            var pitch = model.pitchBias
            for (index in model.means.indices) {
                val standardized = (input[index] - model.means[index]) / model.stds[index]
                yaw += model.yawWeights[index] * standardized
                pitch += model.pitchWeights[index] * standardized
            }
            return floatArrayOf(yaw.coerceIn(-7.0f, 7.0f), pitch.coerceIn(-7.0f, 7.0f))
        }

        if (input.size < 6) {
            return floatArrayOf(0.0f, 0.0f)
        }

        // 未经训练的启发式回退（与 0.37.1 一致）
        val totalYaw = input[0]
        val totalPitch = input[1]
        val prevYawVelocity = input[2]
        val prevPitchVelocity = input[3]
        val speed = input[4]
        val distance = input[5]
        val distanceFactor = (3.0f / (distance + 1.0E-4f)).coerceIn(0.45f, 1.25f)
        val inertiaFactor = (1.0f - speed * 0.2f).coerceIn(0.55f, 1.0f)
        val yawOutput = (totalYaw * 0.62f + prevYawVelocity * 0.28f) * distanceFactor * inertiaFactor
        val pitchOutput = (totalPitch * 0.58f + prevPitchVelocity * 0.24f) * distanceFactor * inertiaFactor
        return floatArrayOf(yawOutput.coerceIn(-7.0f, 7.0f), pitchOutput.coerceIn(-7.0f, 7.0f))
    }

    private fun fitAndroidLinearModel(
        features: FloatArray,
        labels: FloatArray,
        sampleCount: Int,
        featureSize: Int,
    ): AndroidLinearModel {
        require(featureSize > 0) { "Feature size must be positive" }

        val means = FloatArray(featureSize)
        val stds = FloatArray(featureSize)

        for (sample in 0 until sampleCount) {
            val offset = sample * featureSize
            for (index in 0 until featureSize) {
                means[index] += features[offset + index]
            }
        }
        for (index in 0 until featureSize) {
            means[index] /= sampleCount.toFloat()
        }

        for (sample in 0 until sampleCount) {
            val offset = sample * featureSize
            for (index in 0 until featureSize) {
                val delta = features[offset + index] - means[index]
                stds[index] += delta * delta
            }
        }
        for (index in 0 until featureSize) {
            stds[index] = kSqrt(stds[index] / sampleCount.toFloat()).coerceAtLeast(MIN_STDDEV)
        }

        val (yawWeights, yawBias) = fitLinearHead(features, labels, 0, means, stds, sampleCount, featureSize)
        val (pitchWeights, pitchBias) = fitLinearHead(features, labels, 1, means, stds, sampleCount, featureSize)

        return AndroidLinearModel(means, stds, yawWeights, yawBias, pitchWeights, pitchBias)
    }

    @Suppress("LongParameterList")
    private fun fitLinearHead(
        features: FloatArray,
        labels: FloatArray,
        outputIndex: Int,
        means: FloatArray,
        stds: FloatArray,
        sampleCount: Int,
        featureSize: Int,
    ): Pair<FloatArray, Float> {
        val dimension = featureSize + 1
        val matrix = Array(dimension) { DoubleArray(dimension) }
        val vector = DoubleArray(dimension)

        for (sample in 0 until sampleCount) {
            val row = DoubleArray(dimension)
            val offset = sample * featureSize
            for (featureIndex in 0 until featureSize) {
                row[featureIndex] =
                    ((features[offset + featureIndex] - means[featureIndex]) / stds[featureIndex]).toDouble()
            }
            row[featureSize] = 1.0

            val label = labels[sample * 2 + outputIndex].toDouble()
            for (left in 0 until dimension) {
                val leftValue = row[left]
                vector[left] += leftValue * label
                for (right in left until dimension) {
                    matrix[left][right] += leftValue * row[right]
                }
            }
        }

        for (left in 0 until dimension) {
            for (right in 0 until left) {
                matrix[left][right] = matrix[right][left]
            }
        }
        // 岭回归正则项（不惩罚偏置）
        for (index in 0 until featureSize) {
            matrix[index][index] += RIDGE_LAMBDA
        }

        val solution = solveLinearSystem(matrix, vector)
            ?: error("Could not solve linear system for Android fallback model.")

        val weights = FloatArray(featureSize) { solution[it].toFloat() }
        val bias = solution[featureSize].toFloat()
        return weights to bias
    }

    private fun solveLinearSystem(matrix: Array<DoubleArray>, vector: DoubleArray): DoubleArray? {
        val size = vector.size
        val a = Array(size) { matrix[it].clone() }
        val b = vector.clone()

        for (column in 0 until size) {
            var pivotRow = column
            var maxAbs = abs(a[column][column])
            for (row in column + 1 until size) {
                val value = abs(a[row][column])
                if (value > maxAbs) {
                    maxAbs = value
                    pivotRow = row
                }
            }
            if (maxAbs < MIN_PIVOT) {
                return null
            }
            if (pivotRow != column) {
                val tmpRow = a[column]
                a[column] = a[pivotRow]
                a[pivotRow] = tmpRow
                val tmpValue = b[column]
                b[column] = b[pivotRow]
                b[pivotRow] = tmpValue
            }

            val pivot = a[column][column]
            for (index in column until size) {
                a[column][index] /= pivot
            }
            b[column] /= pivot

            for (row in 0 until size) {
                if (row == column) {
                    continue
                }
                val factor = a[row][column]
                if (factor == 0.0) {
                    continue
                }
                for (index in column until size) {
                    a[row][index] -= factor * a[column][index]
                }
                b[row] -= factor * b[column]
            }
        }

        return b
    }

    companion object {
        private const val ANDROID_LINEAR_MODEL_FILENAME = "android-linear.json"
        private const val MIN_STDDEV = 1.0E-4f
        private const val RIDGE_LAMBDA = 0.001
        private const val MIN_PIVOT = 1.0E-12
    }

}

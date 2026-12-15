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
package net.ccbluex.liquidbounce.deeplearn

import ai.djl.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.ccbluex.liquidbounce.config.ConfigSystem.rootFolder
import net.ccbluex.liquidbounce.integration.task.type.Task
import net.ccbluex.liquidbounce.utils.client.clientLogger
import net.ccbluex.liquidbounce.utils.client.env
import java.io.File
import java.util.Locale

/**
 * Deep learning engine bootstrap.
 *
 * PojavBounceNew (Android): 参考手机适配水影 0.37.1 的适配思路 ——
 *  - 手机端优先使用 TFLite 引擎（纯 Java 引擎 + 内置 ARM64 libtensorflowlite_jni.so）
 *  - 若引擎完全不可用，则进入纯 Java 回退模式（岭回归线性模型），
 *    保证 KillAura 的 AI 转头仍然可用
 */
object DeepLearningEngine {

    private val logger = clientLogger("AI")

    private const val TFLITE_ENGINE_NAME = "TFLite"
    private const val PYTORCH_ENGINE_NAME = "PyTorch"
    private const val TFLITE_NATIVE_RESOURCE = "/resources/liquidbounce/native/android/arm64-v8a/libtensorflowlite_jni.so"

    @Volatile
    var isInitialized = false
        private set

    val isSkipping = env("LB_DEEPLEARNING_SKIP", "net.ccbluex.liquidbounce.deeplearning.skip")?.toBoolean()
        ?: false

    /**
     * Android/PojavLauncher 环境检测（与原 pbnew 一致）。
     */
    val runningOnAndroid: Boolean by lazy {
        val vendor = System.getProperty("java.vendor") ?: ""
        val osName = System.getProperty("os.name") ?: ""
        vendor.contains("Android", ignoreCase = true) || osName.contains("Android", ignoreCase = true) ||
            (osName.equals("Linux", ignoreCase = true) && System.getProperty("java.version")?.startsWith("0") == true)
    }

    private val canUseTensorFlowLite: Boolean by lazy {
        runningOnAndroid &&
            hasClass("ai.djl.tflite.engine.TfLiteEngine") &&
            hasClass("org.tensorflow.lite.TensorFlowLite") &&
            hasClass("org.tensorflow.lite.Interpreter")
    }

    /**
     * 当前平台首选的模型引擎名 (TFLite / PyTorch)。
     */
    val preferredModelEngineName: String
        get() = if (canUseTensorFlowLite) TFLITE_ENGINE_NAME else PYTORCH_ENGINE_NAME

    @Volatile
    private var tfliteNativeLoaded = false

    private fun hasClass(className: String): Boolean = runCatching {
        Class.forName(className, false, javaClass.classLoader)
    }.isSuccess

    // Android 上配置目录可能不可写/被清理, 放到 tmpdir 下 (与 0.37.1 一致)
    private val deepLearningFolder = (
        if (runningOnAndroid) {
            File(System.getProperty("java.io.tmpdir", "."), "liquidbounce/deeplearning")
        } else {
            rootFolder.resolve("deeplearning")
        }
    ).apply {
        mkdirs()
    }

    val djlCacheFolder = deepLearningFolder.resolve("djl").apply {
        mkdirs()
    }

    // The game tests keep it outside the game directory, which they wipe before every run
    val enginesCacheFolder = (
        env("LB_DEEPLEARNING_ENGINES", "net.ccbluex.liquidbounce.deeplearning.engines")?.let(::File)
            ?: deepLearningFolder.resolve("engines")
    ).apply {
        mkdirs()
    }

    val modelsFolder = deepLearningFolder.resolve("models").apply {
        mkdirs()
    }

    init {
        System.setProperty("DJL_CACHE_DIR", djlCacheFolder.absolutePath)
        System.setProperty("ENGINE_CACHE_DIR", enginesCacheFolder.absolutePath)

        // Disable tracking of DJL
        System.setProperty("OPT_OUT_TRACKING", "true")

        configurePropertiesForPreferredEngine()

        ModelManager
    }

    private fun configurePropertiesForPreferredEngine() {
        if (canUseTensorFlowLite) {
            System.setProperty("DJL_DEFAULT_ENGINE", TFLITE_ENGINE_NAME)
            System.setProperty("ai.djl.tflite.cpu", "true")
            System.setProperty("PYTORCH_FLAVOR", "cpu")
            logger.info("Configured deep learning preference: TFLite (Android)")
            return
        }

        System.setProperty("DJL_DEFAULT_ENGINE", PYTORCH_ENGINE_NAME)
        // Enforce CPU pytorch flavor (CUDA often conflicts with NVIDIA CUDA and is too large for our use case)
        System.setProperty("PYTORCH_FLAVOR", "cpu")
        logger.info(
            if (runningOnAndroid) {
                "Configured deep learning preference: PyTorch CPU (TFLite classes not found)."
            } else {
                "Configured deep learning preference: PyTorch CPU."
            }
        )
    }

    /**
     * 从 JAR 内提取 Android ARM64 TensorFlow Lite JNI 原生库并加载。
     */
    private fun ensureTensorFlowLiteNativeLoaded() {
        if (!runningOnAndroid || tfliteNativeLoaded) {
            return
        }

        val nativeDir = File(System.getProperty("java.io.tmpdir", "."), "liquidbounce/native").apply {
            mkdirs()
        }
        val nativeFile = nativeDir.resolve("libtensorflowlite_jni.so")
        if (!nativeFile.exists() || nativeFile.length() <= 0L) {
            val stream = javaClass.getResourceAsStream(TFLITE_NATIVE_RESOURCE)
                ?: error("TensorFlow Lite native resource not found: $TFLITE_NATIVE_RESOURCE")
            stream.use { input ->
                nativeFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }

        System.load(nativeFile.absolutePath)
        tfliteNativeLoaded = true
        logger.info("Loaded TensorFlow Lite native library from ${nativeFile.absolutePath}")
    }

    /**
     * 依次尝试首选引擎，最后回退到 DJL 默认引擎。
     * Android 上若全部不可用则返回 null (进入纯 Java 回退预测模式)。
     */
    private fun initializeEngine(): Engine? {
        val preferredOrder = if (canUseTensorFlowLite) {
            arrayOf(TFLITE_ENGINE_NAME, PYTORCH_ENGINE_NAME)
        } else {
            arrayOf(PYTORCH_ENGINE_NAME)
        }

        var lastFailure: Throwable? = null
        for (engineName in preferredOrder) {
            try {
                if (engineName == TFLITE_ENGINE_NAME) {
                    ensureTensorFlowLiteNativeLoaded()
                }
                if (!Engine.hasEngine(engineName)) {
                    error("Engine provider '$engineName' was not discovered.")
                }
                return Engine.getEngine(engineName)
            } catch (throwable: Throwable) {
                lastFailure = throwable
                logger.warn("Deep learning engine '$engineName' is unavailable: ${throwable.message}")
            }
        }

        try {
            return Engine.getInstance()
        } catch (throwable: Throwable) {
            lastFailure = throwable
            logger.warn("Engine.getInstance() failed: ${throwable.message}")
        }

        if (runningOnAndroid) {
            logger.warn("No deep learning engine could be initialized; using pure-Java fallback predictors.")
            return null
        }

        throw IllegalStateException("No compatible deep learning engine could be initialized.", lastFailure)
    }

    @JvmStatic
    @Volatile
    var task: Task? = null

    /**
     * DJL will automatically download engine libraries, as soon we call [Engine.getInstance()],
     * for the platform we are running on.
     *
     * This should be done here,
     * as we want to make sure that the libraries are downloaded
     * before we try to load any models.
     */
    suspend fun init(task: Task) {
        this.task = task
        isInitialized = false

        try {
            logger.info("Initializing engine...")
            val engine = withContext(Dispatchers.IO) {
                initializeEngine()
            }
            if (engine != null) {
                val name = engine.engineName
                val version = engine.version
                val deviceType = engine.defaultDevice().deviceType.uppercase(Locale.ENGLISH)
                logger.info("Using deep learning engine $name $version on $deviceType.")
            }
        } finally {
            this.task = null
        }
        // 【FIX AI 转头】Android: 即使 DJL 引擎不可用也标记就绪,
        // 让 TwoDimensionalRegressionModel 的纯 Java 回退预测/机上训练可用,
        // 不再弹出 "深度学习未初始化, 你的设备可能不支持"。
        if (runningOnAndroid) {
            markInitialized()
            logger.info("Deep learning ready in pure-Java fallback mode (Android).")
        }
    }

    internal fun markInitialized() {
        isInitialized = true
        this.task = null
    }

    internal fun markUnavailable() {
        isInitialized = false
        this.task = null
    }

}

package com.example.deobfuscate.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.deobfuscate.algorithm.AlgorithmParams
import com.example.deobfuscate.algorithm.AlgorithmType
import com.example.deobfuscate.algorithm.ImageCodec
import com.example.deobfuscate.algorithm.ImageDeobfuscator
import com.example.deobfuscate.algorithm.ProcessDirection
import com.example.deobfuscate.util.MediaStoreSaver
import com.example.deobfuscate.util.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val sourceBitmap: Bitmap? = null,
    val resultBitmap: Bitmap? = null,
    val originalWidth: Int = 0,
    val originalHeight: Int = 0,
    val wasDownsampled: Boolean = false,
    val params: AlgorithmParams = AlgorithmParams(),
    val isLoadingImage: Boolean = false,
    val isProcessing: Boolean = false,
    val isSaving: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String = "请先从相册选择一张待恢复或待混淆的图片",
    val isError: Boolean = false,
    val lastSavedPath: String? = null
) {
    val hasImage: Boolean get() = sourceBitmap != null
    val isSquareImage: Boolean
        get() = sourceBitmap != null && sourceBitmap.width == sourceBitmap.height
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var processJob: Job? = null

    fun loadImage(uri: Uri) {
        processJob?.cancel()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingImage = true,
                    isError = false,
                    progress = 0f,
                    statusMessage = "正在按原图 1:1 分辨率读取图片..."
                )
            }

            try {
                val decoded = ImageCodec.loadBitmapSafely(getApplication(), uri)
                val sizeHint = if (decoded.wasDownsampled) {
                    val reason = decoded.downsampleReason ?: "内存限制"
                    "（警告：原图 ${decoded.originalWidth}×${decoded.originalHeight}，因${reason}已降至 ${decoded.bitmap.width}×${decoded.bitmap.height}，像素级解混淆可能变模糊或错位）"
                } else {
                    "（原图 1:1 像素：${decoded.bitmap.width}×${decoded.bitmap.height}）"
                }
                _uiState.update {
                    it.copy(
                        sourceBitmap = decoded.bitmap,
                        resultBitmap = null,
                        originalWidth = decoded.originalWidth,
                        originalHeight = decoded.originalHeight,
                        wasDownsampled = decoded.wasDownsampled,
                        isLoadingImage = false,
                        isError = decoded.wasDownsampled,
                        lastSavedPath = null,
                        statusMessage = "图片已载入$sizeHint"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingImage = false,
                        isError = true,
                        statusMessage = e.message ?: "读取图片失败"
                    )
                }
            }
        }
    }

    /**
     * Promotes the current result bitmap to be the next source input so users can
     * immediately verify round-trip "混淆 -> 解混淆" without saving and re-importing.
     */
    fun useResultAsSource() {
        val current = _uiState.value
        val result = current.resultBitmap ?: return
        val nextDirection = if (current.params.direction == ProcessDirection.ENCRYPT) {
            ProcessDirection.DECRYPT
        } else {
            ProcessDirection.ENCRYPT
        }
        _uiState.update {
            it.copy(
                sourceBitmap = result,
                resultBitmap = null,
                originalWidth = result.width,
                originalHeight = result.height,
                wasDownsampled = false,
                params = it.params.copy(direction = nextDirection),
                progress = 0f,
                isError = false,
                lastSavedPath = null,
                statusMessage = "已将当前结果设为输入（${result.width}×${result.height}），并自动切换为「${nextDirection.label}」"
            )
        }
    }

    fun selectAlgorithm(algorithm: AlgorithmType) {
        _uiState.update { it.copy(params = it.params.copy(algorithm = algorithm), isError = false) }
    }

    fun selectDirection(direction: ProcessDirection) {
        _uiState.update { it.copy(params = it.params.copy(direction = direction), isError = false) }
    }

    fun updateGilbertOffset(ratio: Double) {
        val safe = ratio.coerceIn(0.0, 1.0)
        _uiState.update { it.copy(params = it.params.copy(gilbertOffsetRatio = safe)) }
    }

    fun resetGilbertOffset() {
        updateGilbertOffset(AlgorithmParams.DEFAULT_GILBERT_OFFSET_RATIO)
    }

    fun updateBlockRows(rows: Int) {
        _uiState.update { it.copy(params = it.params.copy(blockRows = rows.coerceIn(2, 32))) }
    }

    fun updateBlockCols(cols: Int) {
        _uiState.update { it.copy(params = it.params.copy(blockCols = cols.coerceIn(2, 32))) }
    }

    fun updateSeedText(text: String) {
        val parsed = text.trim().toLongOrNull() ?: return
        _uiState.update { it.copy(params = it.params.copy(seed = parsed)) }
    }

    fun updateArnoldIterations(iterations: Int) {
        _uiState.update {
            it.copy(params = it.params.copy(arnoldIterations = iterations.coerceIn(1, 100)))
        }
    }

    fun updateArnoldCenterCrop(enabled: Boolean) {
        _uiState.update {
            it.copy(params = it.params.copy(arnoldCenterCropIfNonSquare = enabled))
        }
    }

    fun runProcessing() {
        val current = _uiState.value
        val src = current.sourceBitmap ?: run {
            _uiState.update {
                it.copy(isError = true, statusMessage = "请先选择图片")
            }
            return
        }

        processJob?.cancel()
        processJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    isError = false,
                    progress = 0.05f,
                    lastSavedPath = null,
                    statusMessage = "正在执行${current.params.algorithm.displayName}..."
                )
            }

            try {
                val outcome = ImageDeobfuscator.process(
                    source = src,
                    params = current.params,
                    onProgress = { p ->
                        _uiState.update { it.copy(progress = p.coerceIn(0f, 1f)) }
                    }
                )
                _uiState.update {
                    it.copy(
                        resultBitmap = outcome.bitmap,
                        isProcessing = false,
                        progress = 1f,
                        isError = false,
                        statusMessage = outcome.message
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        progress = 0f,
                        statusMessage = "已取消处理"
                    )
                }
            } catch (e: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        progress = 0f,
                        isError = true,
                        statusMessage = "内存不足，请尝试分辨率更小的图片"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        progress = 0f,
                        isError = true,
                        statusMessage = e.message ?: "处理失败"
                    )
                }
            }
        }
    }

    fun saveResultImage() {
        val current = _uiState.value
        val target = current.resultBitmap ?: run {
            _uiState.update {
                it.copy(isError = true, statusMessage = "暂无可保存的处理结果")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isSaving = true, isError = false, statusMessage = "正在无损保存 PNG 到相册...")
            }

            val prefix = if (current.params.direction == ProcessDirection.DECRYPT) {
                "restored"
            } else {
                "scrambled"
            }
            when (val result = MediaStoreSaver.saveBitmapAsPng(getApplication(), target, prefix)) {
                is SaveResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            isError = false,
                            lastSavedPath = result.displayPath,
                            statusMessage = "已无损保存到：${result.displayPath}"
                        )
                    }
                }
                is SaveResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            isError = true,
                            statusMessage = "保存失败：${result.reason}"
                        )
                    }
                }
            }
        }
    }
}

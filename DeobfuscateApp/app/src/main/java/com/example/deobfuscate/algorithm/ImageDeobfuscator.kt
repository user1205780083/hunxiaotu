package com.example.deobfuscate.algorithm

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Random
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

data class DeobfuscationResult(
    val bitmap: Bitmap,
    val message: String,
    val skipped: Boolean = false
)

object ImageDeobfuscator {

    suspend fun process(
        source: Bitmap,
        params: AlgorithmParams,
        onProgress: (Float) -> Unit = {}
    ): DeobfuscationResult = withContext(Dispatchers.Default) {
        onProgress(0.05f)
        coroutineContext.ensureActive()

        when (params.algorithm) {
            AlgorithmType.GILBERT_CURVE -> {
                val (output, offset) = applyGilbertCurve(
                    source = source,
                    offsetRatio = params.gilbertOffsetRatio,
                    decrypt = params.direction == ProcessDirection.DECRYPT,
                    onProgress = onProgress
                )
                val action = if (params.direction == ProcessDirection.DECRYPT) "解混淆" else "混淆"
                DeobfuscationResult(
                    bitmap = output,
                    message = "已完成空间曲线${action}（${output.width}×${output.height}，偏移 $offset）"
                )
            }

            AlgorithmType.BLOCK_SHUFFLE -> {
                val output = applyBlockShuffle(
                    source = source,
                    rows = params.blockRows.coerceIn(1, 64),
                    cols = params.blockCols.coerceIn(1, 64),
                    seed = params.seed,
                    decrypt = params.direction == ProcessDirection.DECRYPT,
                    onProgress = onProgress
                )
                val action = if (params.direction == ProcessDirection.DECRYPT) "解混淆" else "混淆"
                DeobfuscationResult(
                    bitmap = output,
                    message = "已完成方块${action}（${params.blockRows}×${params.blockCols}，种子 ${params.seed}）"
                )
            }

            AlgorithmType.ROW_COL_SHUFFLE -> {
                val output = applyRowColShuffle(
                    source = source,
                    seed = params.seed,
                    decrypt = params.direction == ProcessDirection.DECRYPT,
                    onProgress = onProgress
                )
                val action = if (params.direction == ProcessDirection.DECRYPT) "解混淆" else "混淆"
                DeobfuscationResult(
                    bitmap = output,
                    message = "已完成行列${action}（种子 ${params.seed}）"
                )
            }

            AlgorithmType.ARNOLD_CAT_MAP -> {
                applyArnoldCatMap(
                    source = source,
                    iterations = params.arnoldIterations.coerceIn(1, 200),
                    decrypt = params.direction == ProcessDirection.DECRYPT,
                    centerCropIfNonSquare = params.arnoldCenterCropIfNonSquare,
                    onProgress = onProgress
                )
            }
        }
    }

    private suspend fun applyGilbertCurve(
        source: Bitmap,
        offsetRatio: Double,
        decrypt: Boolean,
        onProgress: (Float) -> Unit
    ): Pair<Bitmap, Int> {
        val width = source.width
        val height = source.height
        val total = width * height
        val srcPixels = IntArray(total)
        val dstPixels = IntArray(total)
        source.getPixels(srcPixels, 0, width, 0, 0, width, height)
        onProgress(0.2f)
        coroutineContext.ensureActive()

        val curve = IntArray(total)
        var cursor = 0
        if (width >= height) {
            generateGilbert2d(
                x = 0,
                y = 0,
                ax = width,
                ay = 0,
                bx = 0,
                by = height,
                imageWidth = width,
                emitIndex = { index ->
                    curve[cursor] = index
                    cursor++
                }
            )
        } else {
            generateGilbert2d(
                x = 0,
                y = 0,
                ax = 0,
                ay = height,
                bx = width,
                by = 0,
                imageWidth = width,
                emitIndex = { index ->
                    curve[cursor] = index
                    cursor++
                }
            )
        }

        onProgress(0.55f)
        coroutineContext.ensureActive()

        // Use Long rounding + floorMod to avoid Int overflow and negative modulo edge cases.
        val totalLong = total.toLong()
        val rawOffset = (offsetRatio * totalLong.toDouble()).roundToLong()
        val offset = Math.floorMod(rawOffset, totalLong).toInt()

        val reportStep = (total / 10).coerceAtLeast(1)
        if (decrypt) {
            for (i in 0 until total) {
                val targetIndex = curve[i]
                val shifted = i + offset
                val sourceCurvePos = if (shifted >= total) shifted - total else shifted
                dstPixels[targetIndex] = srcPixels[curve[sourceCurvePos]]
                if (i % reportStep == 0) {
                    coroutineContext.ensureActive()
                    onProgress(0.55f + 0.4f * (i.toFloat() / total.toFloat()))
                }
            }
        } else {
            for (i in 0 until total) {
                val shifted = i + offset
                val targetCurvePos = if (shifted >= total) shifted - total else shifted
                dstPixels[curve[targetCurvePos]] = srcPixels[curve[i]]
                if (i % reportStep == 0) {
                    coroutineContext.ensureActive()
                    onProgress(0.55f + 0.4f * (i.toFloat() / total.toFloat()))
                }
            }
        }

        onProgress(0.96f)
        val output = Bitmap.createBitmap(dstPixels, width, height, Bitmap.Config.ARGB_8888)
        output.setHasAlpha(source.hasAlpha())
        onProgress(1f)
        return output to offset
    }

    /**
     * Standard generalized Hilbert curve (Gilbert 2D) generator for arbitrary rectangles.
     * Writes linear pixel indices (y * imageWidth + x) without boxing coordinates.
     */
    private fun generateGilbert2d(
        x: Int,
        y: Int,
        ax: Int,
        ay: Int,
        bx: Int,
        by: Int,
        imageWidth: Int,
        emitIndex: (Int) -> Unit
    ) {
        val w = abs(ax + ay)
        val h = abs(bx + by)

        val dax = Integer.signum(ax)
        val day = Integer.signum(ay)
        val dbx = Integer.signum(bx)
        val dby = Integer.signum(by)

        if (h == 1) {
            var cx = x
            var cy = y
            for (i in 0 until w) {
                emitIndex(cy * imageWidth + cx)
                cx += dax
                cy += day
            }
            return
        }

        if (w == 1) {
            var cx = x
            var cy = y
            for (i in 0 until h) {
                emitIndex(cy * imageWidth + cx)
                cx += dbx
                cy += dby
            }
            return
        }

        // Use Math.floorDiv to match classic JS Math.floor(v / 2) used by Tomato/Gilbert2D.
        var ax2 = Math.floorDiv(ax, 2)
        var ay2 = Math.floorDiv(ay, 2)
        var bx2 = Math.floorDiv(bx, 2)
        var by2 = Math.floorDiv(by, 2)

        val w2 = abs(ax2 + ay2)
        val h2 = abs(bx2 + by2)

        if (2 * w > 3 * h) {
            if ((w2 % 2 != 0) && (w > 2)) {
                ax2 += dax
                ay2 += day
            }
            generateGilbert2d(x, y, ax2, ay2, bx, by, imageWidth, emitIndex)
            generateGilbert2d(x + ax2, y + ay2, ax - ax2, ay - ay2, bx, by, imageWidth, emitIndex)
        } else {
            if ((h2 % 2 != 0) && (h > 2)) {
                bx2 += dbx
                by2 += dby
            }
            generateGilbert2d(x, y, bx2, by2, ax2, ay2, imageWidth, emitIndex)
            generateGilbert2d(x + bx2, y + by2, ax, ay, bx - bx2, by - by2, imageWidth, emitIndex)
            generateGilbert2d(
                x + (ax - dax) + (bx2 - dbx),
                y + (ay - day) + (by2 - dby),
                -bx2,
                -by2,
                -(ax - ax2),
                -(ay - ay2),
                imageWidth,
                emitIndex
            )
        }
    }

    private suspend fun applyBlockShuffle(
        source: Bitmap,
        rows: Int,
        cols: Int,
        seed: Long,
        decrypt: Boolean,
        onProgress: (Float) -> Unit
    ): Bitmap {
        val width = source.width
        val height = source.height
        val total = width * height
        val srcPixels = IntArray(total)
        val dstPixels = IntArray(total)
        source.getPixels(srcPixels, 0, width, 0, 0, width, height)
        // Copy unchanged remainder pixels on the right/bottom borders when not evenly divisible.
        System.arraycopy(srcPixels, 0, dstPixels, 0, total)
        onProgress(0.2f)
        coroutineContext.ensureActive()

        val blockW = width / cols
        val blockH = height / rows
        if (blockW <= 0 || blockH <= 0) {
            onProgress(1f)
            return Bitmap.createBitmap(srcPixels, width, height, Bitmap.Config.ARGB_8888)
        }

        val blockCount = rows * cols
        val perm = createPermutation(blockCount, Random(seed))

        for (i in 0 until blockCount) {
            val mapped = perm[i]
            val srcBlock = if (decrypt) mapped else i
            val dstBlock = if (decrypt) i else mapped

            val srcRow = srcBlock / cols
            val srcCol = srcBlock % cols
            val dstRow = dstBlock / cols
            val dstCol = dstBlock % cols

            val srcStartY = srcRow * blockH
            val srcStartX = srcCol * blockW
            val dstStartY = dstRow * blockH
            val dstStartX = dstCol * blockW

            for (dy in 0 until blockH) {
                val srcOffset = (srcStartY + dy) * width + srcStartX
                val dstOffset = (dstStartY + dy) * width + dstStartX
                System.arraycopy(srcPixels, srcOffset, dstPixels, dstOffset, blockW)
            }

            if (i % cols == 0) {
                coroutineContext.ensureActive()
                onProgress(0.2f + 0.75f * (i.toFloat() / blockCount.toFloat()))
            }
        }

        onProgress(0.98f)
        val output = Bitmap.createBitmap(dstPixels, width, height, Bitmap.Config.ARGB_8888)
        output.setHasAlpha(source.hasAlpha())
        onProgress(1f)
        return output
    }

    private suspend fun applyRowColShuffle(
        source: Bitmap,
        seed: Long,
        decrypt: Boolean,
        onProgress: (Float) -> Unit
    ): Bitmap {
        val width = source.width
        val height = source.height
        val total = width * height
        val srcPixels = IntArray(total)
        val dstPixels = IntArray(total)
        source.getPixels(srcPixels, 0, width, 0, 0, width, height)
        onProgress(0.2f)
        coroutineContext.ensureActive()

        val rowPerm = createPermutation(height, Random(seed))
        val colPerm = createPermutation(width, Random(seed xor 0x5DEECE66DL))

        val reportStep = (height / 10).coerceAtLeast(1)
        // Encrypt: (y, x) -> (rowPerm[y], colPerm[x])
        // Decrypt (exact reverse): (rowPerm[y], colPerm[x]) -> (y, x)
        if (decrypt) {
            for (y in 0 until height) {
                val dstRowOffset = y * width
                val srcRowOffset = rowPerm[y] * width
                for (x in 0 until width) {
                    dstPixels[dstRowOffset + x] = srcPixels[srcRowOffset + colPerm[x]]
                }
                if (y % reportStep == 0) {
                    coroutineContext.ensureActive()
                    onProgress(0.2f + 0.75f * (y.toFloat() / height.toFloat()))
                }
            }
        } else {
            for (y in 0 until height) {
                val srcRowOffset = y * width
                val dstRowOffset = rowPerm[y] * width
                for (x in 0 until width) {
                    dstPixels[dstRowOffset + colPerm[x]] = srcPixels[srcRowOffset + x]
                }
                if (y % reportStep == 0) {
                    coroutineContext.ensureActive()
                    onProgress(0.2f + 0.75f * (y.toFloat() / height.toFloat()))
                }
            }
        }

        onProgress(0.98f)
        val output = Bitmap.createBitmap(dstPixels, width, height, Bitmap.Config.ARGB_8888)
        output.setHasAlpha(source.hasAlpha())
        onProgress(1f)
        return output
    }

    private suspend fun applyArnoldCatMap(
        source: Bitmap,
        iterations: Int,
        decrypt: Boolean,
        centerCropIfNonSquare: Boolean,
        onProgress: (Float) -> Unit
    ): DeobfuscationResult {
        val isSquare = source.width == source.height
        if (!isSquare && !centerCropIfNonSquare) {
            onProgress(1f)
            return DeobfuscationResult(
                bitmap = source.copy(Bitmap.Config.ARGB_8888, false),
                message = "原图为非正方形（${source.width}×${source.height}），已按设置跳过 Arnold 变换。",
                skipped = true
            )
        }

        val working = if (isSquare) {
            source
        } else {
            val size = min(source.width, source.height)
            val left = (source.width - size) / 2
            val top = (source.height - size) / 2
            Bitmap.createBitmap(source, left, top, size, size)
        }

        val n = working.width
        val total = n * n
        var srcBuf = IntArray(total)
        var dstBuf = IntArray(total)
        working.getPixels(srcBuf, 0, n, 0, 0, n, n)
        if (working !== source && !working.isRecycled) {
            working.recycle()
        }

        onProgress(0.15f)
        coroutineContext.ensureActive()

        for (step in 0 until iterations) {
            if (decrypt) {
                for (y in 0 until n) {
                    val rowBase = y * n
                    for (x in 0 until n) {
                        val nx = Math.floorMod(2 * x - y, n)
                        val ny = Math.floorMod(-x + y, n)
                        dstBuf[ny * n + nx] = srcBuf[rowBase + x]
                    }
                }
            } else {
                for (y in 0 until n) {
                    val rowBase = y * n
                    for (x in 0 until n) {
                        val nx = Math.floorMod(x + y, n)
                        val ny = Math.floorMod(x + 2 * y, n)
                        dstBuf[ny * n + nx] = srcBuf[rowBase + x]
                    }
                }
            }

            val tmp = srcBuf
            srcBuf = dstBuf
            dstBuf = tmp

            coroutineContext.ensureActive()
            onProgress(0.15f + 0.8f * ((step + 1).toFloat() / iterations.toFloat()))
        }

        val resultBitmap = Bitmap.createBitmap(srcBuf, n, n, Bitmap.Config.ARGB_8888)
        resultBitmap.setHasAlpha(source.hasAlpha())
        onProgress(1f)
        val action = if (decrypt) "逆变换" else "正变换"
        val cropNote = if (isSquare) "" else "，已自动居中裁剪为 ${n}×${n}"
        return DeobfuscationResult(
            bitmap = resultBitmap,
            message = "已完成 Arnold ${action}（${iterations} 次${cropNote}）"
        )
    }

    private fun createPermutation(size: Int, random: Random): IntArray {
        val perm = IntArray(size) { it }
        for (i in size - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = perm[i]
            perm[i] = perm[j]
            perm[j] = tmp
        }
        return perm
    }
}

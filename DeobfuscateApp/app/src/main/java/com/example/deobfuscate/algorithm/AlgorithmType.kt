package com.example.deobfuscate.algorithm

import kotlin.math.sqrt

enum class AlgorithmType(
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    GILBERT_CURVE(
        displayName = "空间曲线置乱",
        shortLabel = "曲线",
        description = "Gilbert 2D 广义 Hilbert 曲线像素重排（常见小番茄混淆原理），支持自定义偏移比例。"
    ),
    BLOCK_SHUFFLE(
        displayName = "方块置乱",
        shortLabel = "方块",
        description = "将图片按行列切分网格后依据确定性随机种子重排方块，适合九宫格或块状混淆图。"
    ),
    ROW_COL_SHUFFLE(
        displayName = "行列置乱",
        shortLabel = "行列",
        description = "基于随机种子生成行与列置换序列，对整行与整列执行可逆逆置换。"
    ),
    ARNOLD_CAT_MAP(
        displayName = "Arnold 置乱",
        shortLabel = "猫脸",
        description = "经典猫脸变换（Cat Map）精确逆映射，适用于正方形图像或居中裁剪后处理。"
    )
}

enum class ProcessDirection(val label: String) {
    DECRYPT("解混淆"),
    ENCRYPT("混淆")
}

data class AlgorithmParams(
    val algorithm: AlgorithmType = AlgorithmType.GILBERT_CURVE,
    val direction: ProcessDirection = ProcessDirection.DECRYPT,
    val gilbertOffsetRatio: Double = DEFAULT_GILBERT_OFFSET_RATIO,
    val blockRows: Int = 8,
    val blockCols: Int = 8,
    val seed: Long = 2025L,
    val arnoldIterations: Int = 10,
    val arnoldCenterCropIfNonSquare: Boolean = true
) {
    companion object {
        val DEFAULT_GILBERT_OFFSET_RATIO: Double = (sqrt(5.0) - 1.0) / 2.0
    }
}

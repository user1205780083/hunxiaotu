package com.example.deobfuscate.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.deobfuscate.algorithm.AlgorithmParams
import com.example.deobfuscate.algorithm.AlgorithmType
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ParameterControlsCard(
    params: AlgorithmParams,
    hasImage: Boolean,
    isSquareImage: Boolean,
    onGilbertOffsetChange: (Double) -> Unit,
    onResetGilbertOffset: () -> Unit,
    onBlockRowsChange: (Int) -> Unit,
    onBlockColsChange: (Int) -> Unit,
    onSeedChange: (String) -> Unit,
    onArnoldIterationsChange: (Int) -> Unit,
    onArnoldCenterCropChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = params.algorithm.displayName,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = params.algorithm.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (params.algorithm) {
                AlgorithmType.GILBERT_CURVE -> GilbertControls(
                    offsetRatio = params.gilbertOffsetRatio,
                    onOffsetChange = onGilbertOffsetChange,
                    onReset = onResetGilbertOffset
                )

                AlgorithmType.BLOCK_SHUFFLE -> BlockShuffleControls(
                    rows = params.blockRows,
                    cols = params.blockCols,
                    seed = params.seed,
                    onRowsChange = onBlockRowsChange,
                    onColsChange = onBlockColsChange,
                    onSeedChange = onSeedChange
                )

                AlgorithmType.ROW_COL_SHUFFLE -> SeedInputRow(
                    seed = params.seed,
                    onSeedChange = onSeedChange
                )

                AlgorithmType.ARNOLD_CAT_MAP -> ArnoldControls(
                    iterations = params.arnoldIterations,
                    centerCropIfNonSquare = params.arnoldCenterCropIfNonSquare,
                    showNonSquareHint = hasImage && !isSquareImage,
                    onIterationsChange = onArnoldIterationsChange,
                    onCenterCropChange = onArnoldCenterCropChange
                )
            }
        }
    }
}

@Composable
private fun GilbertControls(
    offsetRatio: Double,
    onOffsetChange: (Double) -> Unit,
    onReset: () -> Unit
) {
    val formatted = String.format(Locale.US, "%.10f", offsetRatio)
    var inputText by remember { mutableStateOf(formatted) }

    LaunchedEffect(offsetRatio) {
        val currentParsed = inputText.toDoubleOrNull()
        if (currentParsed == null || kotlin.math.abs(currentParsed - offsetRatio) > 1e-12) {
            inputText = formatted
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "偏移比例：$formatted",
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(onClick = onReset) {
            Text(text = "恢复黄金分割")
        }
    }

    Slider(
        value = offsetRatio.toFloat().coerceIn(0f, 1f),
        onValueChange = { value -> onOffsetChange(value.toDouble()) },
        valueRange = 0f..1f
    )

    OutlinedTextField(
        value = inputText,
        onValueChange = { raw ->
            inputText = raw
            raw.trim().toDoubleOrNull()?.let { parsed ->
                if (parsed in 0.0..1.0) {
                    onOffsetChange(parsed)
                }
            }
        },
        label = { Text("精确偏移比例（默认 (sqrt(5)-1)/2）") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun BlockShuffleControls(
    rows: Int,
    cols: Int,
    seed: Long,
    onRowsChange: (Int) -> Unit,
    onColsChange: (Int) -> Unit,
    onSeedChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "行数：$rows 行",
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = rows.toFloat(),
            onValueChange = { value -> onRowsChange(value.roundToInt()) },
            valueRange = 2f..32f,
            steps = 29
        )

        Text(
            text = "列数：$cols 列",
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = cols.toFloat(),
            onValueChange = { value -> onColsChange(value.roundToInt()) },
            valueRange = 2f..32f,
            steps = 29
        )

        SeedInputRow(seed = seed, onSeedChange = onSeedChange)
    }
}

@Composable
private fun SeedInputRow(
    seed: Long,
    onSeedChange: (String) -> Unit
) {
    var text by remember { mutableStateOf(seed.toString()) }

    LaunchedEffect(seed) {
        if (text.trim().toLongOrNull() != seed) {
            text = seed.toString()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            onSeedChange(raw)
        },
        label = { Text("随机种子（整数）") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ArnoldControls(
    iterations: Int,
    centerCropIfNonSquare: Boolean,
    showNonSquareHint: Boolean,
    onIterationsChange: (Int) -> Unit,
    onCenterCropChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "迭代次数：$iterations 次",
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = iterations.toFloat(),
            onValueChange = { value -> onIterationsChange(value.roundToInt()) },
            valueRange = 1f..50f,
            steps = 48
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "非正方形自动居中裁剪",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "关闭后遇到非正方形图片将跳过处理",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = centerCropIfNonSquare,
                onCheckedChange = onCenterCropChange
            )
        }

        if (showNonSquareHint) {
            Text(
                text = "提示：当前图片不是正方形，Arnold 猫脸变换需要 n×n 尺寸。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

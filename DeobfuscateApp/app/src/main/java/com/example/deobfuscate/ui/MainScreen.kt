package com.example.deobfuscate.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.deobfuscate.algorithm.AlgorithmType
import com.example.deobfuscate.algorithm.ProcessDirection
import com.example.deobfuscate.ui.components.ImagePreviewCard
import com.example.deobfuscate.ui.components.ParameterControlsCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.loadImage(uri)
        }
    }

    val openPhotoPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "混淆图恢复",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = openPhotoPicker,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = if (state.hasImage) "换图" else "选图")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Image preview with press-and-hold original comparison
            ImagePreviewCard(
                sourceBitmap = state.sourceBitmap,
                resultBitmap = state.resultBitmap,
                isLoading = state.isLoadingImage,
                onPickImage = openPhotoPicker
            )

            // Progress indicator when running algorithm
            if (state.isProcessing || state.isSaving) {
                LinearProgressIndicator(
                    progress = { if (state.isSaving) 1f else state.progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Status banner
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (state.isError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                }
            ) {
                Text(
                    text = state.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.isError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }

            // Direction switch: Decrypt / Encrypt
            val directions = ProcessDirection.entries
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                directions.forEachIndexed { index, dir ->
                    SegmentedButton(
                        selected = state.params.direction == dir,
                        onClick = { viewModel.selectDirection(dir) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = directions.size
                        )
                    ) {
                        Text(text = dir.label)
                    }
                }
            }

            // Algorithm selection tabs
            val algorithms = AlgorithmType.entries
            val selectedTabIndex = algorithms.indexOf(state.params.algorithm).coerceAtLeast(0)
            TabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                algorithms.forEachIndexed { index, algo ->
                    Tab(
                        selected = index == selectedTabIndex,
                        onClick = { viewModel.selectAlgorithm(algo) },
                        text = {
                            Text(
                                text = algo.shortLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }

            // Algorithm parameters card
            ParameterControlsCard(
                params = state.params,
                hasImage = state.hasImage,
                isSquareImage = state.isSquareImage,
                onGilbertOffsetChange = viewModel::updateGilbertOffset,
                onResetGilbertOffset = viewModel::resetGilbertOffset,
                onBlockRowsChange = viewModel::updateBlockRows,
                onBlockColsChange = viewModel::updateBlockCols,
                onSeedChange = viewModel::updateSeedText,
                onArnoldIterationsChange = viewModel::updateArnoldIterations,
                onArnoldCenterCropChange = viewModel::updateArnoldCenterCrop
            )

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = viewModel::runProcessing,
                    enabled = state.hasImage && !state.isProcessing && !state.isLoadingImage,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val actionLabel = if (state.params.direction == ProcessDirection.DECRYPT) {
                        "一键恢复"
                    } else {
                        "一键混淆"
                    }
                    Text(text = if (state.isProcessing) "处理中..." else actionLabel)
                }

                OutlinedButton(
                    onClick = viewModel::saveResultImage,
                    enabled = state.resultBitmap != null && !state.isSaving && !state.isProcessing,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SaveAlt,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = if (state.isSaving) "保存中..." else "保存 PNG")
                }
            }

            if (state.resultBitmap != null) {
                FilledTonalButton(
                    onClick = viewModel::useResultAsSource,
                    enabled = !state.isProcessing && !state.isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SwapVert,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "将当前结果设为输入（快速验证混淆⇄解混淆）")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

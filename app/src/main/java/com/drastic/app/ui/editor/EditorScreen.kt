package com.drastic.app.ui.editor

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.drastic.app.R
import com.drastic.app.data.Unit as MeasureUnit
import com.drastic.app.util.ImageSaver
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val transform = remember { CanvasTransform() }

    var pendingPoint by remember { mutableStateOf<Offset?>(null) }
    var addMenuExpanded by remember { mutableStateOf(false) }
    var editingLineId by remember { mutableStateOf<Long?>(null) }
    var lengthInput by remember { mutableStateOf("") }

    val projectName = viewModel.project?.name ?: stringResource(R.string.untitled)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(projectName) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                actions = {
                    // Unit selector: cm / mm / m
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MeasureUnit.entries.forEach { u ->
                            FilterChip(
                                selected = viewModel.unit == u,
                                onClick = { viewModel.unit = u },
                                label = { Text(u.label) }
                            )
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            val bmp = viewModel.renderBitmap()
                            val name = "Drastic_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())}.png"
                            val result = if (bmp != null) {
                                ImageSaver.saveToGallery(context, bmp, name)
                            } else {
                                Result.failure(IllegalStateException("no bitmap"))
                            }
                            Toast.makeText(
                                context,
                                if (result.isSuccess) R.string.saved_to_gallery else R.string.save_failed,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }) {
                        Icon(Icons.Default.Save, contentDescription = stringResource(R.string.save_image))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (viewModel.addingLine) {
                    Text(
                        text = stringResource(
                            if (pendingPoint == null) R.string.tap_first_point
                            else R.string.tap_second_point
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Zero-height anchor directly above the button; the popup grows
                    // upward from it, horizontally centered over the Add button.
                    Box {
                        if (addMenuExpanded) {
                            Popup(
                                alignment = Alignment.BottomCenter,
                                offset = IntOffset(0, with(density) { -8.dp.roundToPx() }),
                                onDismissRequest = { addMenuExpanded = false },
                                properties = PopupProperties(dismissOnClickOutside = true)
                            ) {
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.clickable {
                                            addMenuExpanded = false
                                            pendingPoint = null
                                            viewModel.toggleAddingLine()
                                        },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Straighten,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(start = 20.dp, top = 14.dp, bottom = 14.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.line),
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.padding(end = 24.dp, top = 14.dp, bottom = 14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = { addMenuExpanded = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(28.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.add), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            MeasureCanvas(
                image = viewModel.bitmap,
                lines = { viewModel.lines.toList() },
                transform = transform,
                addingLine = viewModel.addingLine,
                labelFor = { viewModel.formatLength(it) },
                onAddPoint = { imgPoint ->
                    val first = pendingPoint
                    if (first == null) {
                        pendingPoint = imgPoint
                    } else {
                        viewModel.addLine(first.x, first.y, imgPoint.x, imgPoint.y)
                        pendingPoint = null
                        viewModel.addingLine = false
                    }
                },
                onEndpointMoved = { id, isStart, imgPoint ->
                    viewModel.moveEndpoint(id, isStart, imgPoint.x, imgPoint.y)
                },
                onLabelTapped = { id ->
                    editingLineId = id
                    val line = viewModel.lines.firstOrNull { it.id == id }
                    val cm = line?.lengthCm
                    lengthInput = if (cm != null) {
                        String.format(Locale.getDefault(), "%.2f", viewModel.unit.fromCm(cm))
                    } else ""
                }
            )
        }
    }

    editingLineId?.let { id ->
        AlertDialog(
            onDismissRequest = { editingLineId = null },
            title = { Text(stringResource(R.string.length_hint)) },
            text = {
                OutlinedTextField(
                    value = lengthInput,
                    onValueChange = { lengthInput = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                    label = { Text(viewModel.unit.label) },
                    suffix = { Text(viewModel.unit.label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    trailingIcon = {
                        Icon(Icons.Default.Check, contentDescription = null)
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    lengthInput.replace(',', '.').toDoubleOrNull()?.let {
                        viewModel.setLength(id, it)
                    }
                    editingLineId = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { editingLineId = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

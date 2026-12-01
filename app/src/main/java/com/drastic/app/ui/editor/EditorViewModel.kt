package com.drastic.app.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.drastic.app.data.MeasureLine
import com.drastic.app.data.Project
import com.drastic.app.data.ProjectRepository
import com.drastic.app.data.Unit
import kotlinx.coroutines.launch
import java.util.Locale

class EditorViewModel(
    private val repository: ProjectRepository,
    private val projectId: Long
) : ViewModel() {

    var project by mutableStateOf<Project?>(null)
        private set
    var bitmap by mutableStateOf<Bitmap?>(null)
        private set
    val lines = mutableStateListOf<MeasureLine>()
    var unit by mutableStateOf(Unit.CM)
    var addingLine by mutableStateOf(false)

    init {
        viewModelScope.launch {
            val p = repository.getProject(projectId) ?: return@launch
            project = p
            bitmap = repository.loadBitmap(p)
            lines.clear()
            lines.addAll(MeasureLine.listFromJson(p.linesJson))
        }
    }

    fun toggleAddingLine() {
        addingLine = !addingLine
    }

    fun addLine(x1: Float, y1: Float, x2: Float, y2: Float) {
        val id = (lines.maxOfOrNull { it.id } ?: 0L) + 1L
        lines.add(MeasureLine(id, x1, y1, x2, y2))
        persist()
    }

    fun moveEndpoint(lineId: Long, isStart: Boolean, x: Float, y: Float) {
        val i = lines.indexOfFirst { it.id == lineId }
        if (i < 0) return
        val l = lines[i]
        lines[i] = if (isStart) l.copy(x1 = x, y1 = y) else l.copy(x2 = x, y2 = y)
        persist()
    }

    fun setLength(lineId: Long, lengthInCurrentUnit: Double) {
        val cm = unit.toCm(lengthInCurrentUnit)
        val i = lines.indexOfFirst { it.id == lineId }
        if (i < 0) return
        lines[i] = lines[i].copy(lengthCm = cm)
        persist()
    }

    fun removeLine(lineId: Long) {
        lines.removeAll { it.id == lineId }
        persist()
    }

    fun formatLength(line: MeasureLine): String {
        val cm = line.lengthCm ?: return ""
        return String.format(Locale.getDefault(), "%.1f %s", unit.fromCm(cm), unit.label)
    }

    private fun persist() {
        val p = project ?: return
        viewModelScope.launch { repository.saveLines(p, lines.toList()) }
    }

    /**
     * Renders the photo plus all measurement lines and labels into a new bitmap,
     * ready to be saved to the gallery.
     */
    fun renderBitmap(): Bitmap? {
        val src = bitmap ?: return null
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(out)
        canvas.drawBitmap(src, 0f, 0f, null)

        // Scale drawing metrics with the image so labels stay readable at any resolution.
        val k = maxOf(src.width, src.height) / 1200f
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#FF6B4A")
            strokeWidth = 5f * k
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.FILL
        }
        val pointRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#FF6B4A")
            strokeWidth = 4f * k
            style = Paint.Style.STROKE
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 44f * k
            isFakeBoldText = true
        }
        // Same solid accent color as the on-screen label pill.
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#FF6B4A")
            style = Paint.Style.FILL
        }

        for (line in lines) {
            canvas.drawLine(line.x1, line.y1, line.x2, line.y2, linePaint)
            for (px in floatArrayOf(line.x1, line.x2)) {
                val py = if (px == line.x1) line.y1 else line.y2
                canvas.drawCircle(px, py, 11f * k, pointPaint)
                canvas.drawCircle(px, py, 11f * k, pointRing)
            }
            val label = formatLength(line).ifEmpty { "set length" }
            val mx = (line.x1 + line.x2) / 2f
            val my = (line.y1 + line.y2) / 2f
            val tw = textPaint.measureText(label)
            val padX = 20f * k
            val padY = 13f * k
            val pillH = textPaint.textSize + 2 * padY
            val gap = 42f * k
            val rect = RectF(
                mx - tw / 2 - padX, my - gap - pillH,
                mx + tw / 2 + padX, my - gap
            )
            val corner = 22f * k
            canvas.drawRoundRect(rect, corner, corner, pillPaint)
            val baseline = rect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
            canvas.drawText(label, mx - tw / 2, baseline, textPaint)
        }
        return out
    }

    companion object {
        fun factory(repository: ProjectRepository, projectId: Long): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { EditorViewModel(repository, projectId) }
            }
    }
}

package com.drastic.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

class ProjectRepository(
    private val dao: ProjectDao,
    private val context: Context
) {
    private val imagesDir: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun observeProjects(): Flow<List<Project>> = dao.observeAll()

    suspend fun getProject(id: Long): Project? = dao.getById(id)

    /**
     * Copies the image at [sourceUri] into app-private storage and creates a new
     * project. Returns the new project id.
     */
    suspend fun createProjectFrom(sourceUri: Uri, name: String): Long = withContext(Dispatchers.IO) {
        val ext = when (context.contentResolver.getType(sourceUri)?.substringAfterLast('/')) {
            "png" -> "png"
            "webp" -> "webp"
            else -> "jpg"
        }
        val dest = File(imagesDir, "${UUID.randomUUID()}.${ext}")
        context.contentResolver.openInputStream(sourceUri).use { input ->
            FileOutputStream(dest).use { output -> input!!.copyTo(output) }
        }
        val now = System.currentTimeMillis()
        dao.insert(
            Project(
                name = name.ifBlank { "Measurement" },
                imagePath = dest.absolutePath,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun rename(project: Project, name: String) {
        dao.update(project.copy(name = name, updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveLines(project: Project, lines: List<MeasureLine>) {
        dao.update(
            project.copy(
                linesJson = MeasureLine.listToJson(lines),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun delete(project: Project) = withContext(Dispatchers.IO) {
        dao.delete(project)
        runCatching { File(project.imagePath).delete() }
    }

    /** Decodes the project image, downscaled to [maxDim] on its longest side. */
    suspend fun loadBitmap(project: Project, maxDim: Int = 2048): Bitmap? =
        withContext(Dispatchers.IO) {
            val path = project.imagePath
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val sample = if (max(bounds.outWidth, bounds.outHeight) > maxDim) {
                var s = 1
                while (max(bounds.outWidth, bounds.outHeight) / s > maxDim) s *= 2
                s
            } else 1
            BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }
}

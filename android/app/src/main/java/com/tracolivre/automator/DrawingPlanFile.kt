package com.tracolivre.automator

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID

data class SavedDrawingPlan(
    val id: String,
    val name: String,
    val imageAspect: Float,
    val strokes: List<TraceStroke>
)

object DrawingPlanFile {
    private const val FILE_NAME = "drawing-plan.bin"
    private const val SAVED_DIRECTORY = "saved-drawings"
    private const val FORMAT_VERSION = 5
    private const val SAVED_FORMAT_VERSION = 1
    private const val MAX_STROKES = 1600
    private const val MAX_POINTS = 120

    fun write(context: Context, strokes: List<TraceStroke>) {
        DataOutputStream(BufferedOutputStream(context.openFileOutput(FILE_NAME, Context.MODE_PRIVATE))).use { output ->
            output.writeInt(FORMAT_VERSION)
            output.writeInt(strokes.size)
            strokes.forEach { stroke ->
                output.writeInt(stroke.points.size)
                stroke.points.forEach { point ->
                    output.writeFloat(point.x)
                    output.writeFloat(point.y)
                }
            }
        }
    }

    fun read(context: Context): List<TraceStroke> {
        DataInputStream(BufferedInputStream(context.openFileInput(FILE_NAME))).use { input ->
            val formatVersion = input.readInt()
            require(formatVersion in 1..FORMAT_VERSION) { "Formato de desenho incompatível." }
            val strokeCount = input.readInt()
            require(strokeCount in 1..MAX_STROKES) { "Quantidade de traços inválida." }
            return List(strokeCount) {
                if (formatVersion == 2) input.readInt()
                val pointCount = input.readInt()
                // Version 4 stored a color per stroke; discard it when loading an older plan.
                if (formatVersion == 4) input.readInt()
                require(pointCount in 2..MAX_POINTS) { "Traço inválido." }
                TraceStroke(List(pointCount) {
                    TracePoint(input.readFloat(), input.readFloat())
                })
            }
        }
    }

    fun saveNamed(
        context: Context,
        name: String,
        imageAspect: Float,
        strokes: List<TraceStroke>
    ): SavedDrawingPlan {
        val safeName = name.trim().take(48)
        require(safeName.isNotBlank()) { "Dê um nome ao desenho." }
        require(imageAspect.isFinite() && imageAspect > 0f) { "Proporção de imagem inválida." }
        require(strokes.isNotEmpty() && strokes.size <= MAX_STROKES) { "Quantidade de traços inválida." }
        val id = UUID.randomUUID().toString()
        val directory = File(context.filesDir, SAVED_DIRECTORY)
        check(directory.isDirectory || directory.mkdirs()) { "Não foi possível criar a pasta de desenhos." }
        DataOutputStream(BufferedOutputStream(File(directory, "$id.plan").outputStream())).use { output ->
            output.writeInt(SAVED_FORMAT_VERSION)
            output.writeUTF(safeName)
            output.writeFloat(imageAspect)
            output.writeInt(strokes.size)
            strokes.forEach { stroke ->
                require(stroke.points.size in 2..MAX_POINTS) { "Traço inválido." }
                output.writeInt(stroke.points.size)
                stroke.points.forEach { point ->
                    output.writeFloat(point.x)
                    output.writeFloat(point.y)
                }
            }
        }
        return SavedDrawingPlan(id, safeName, imageAspect, strokes)
    }

    fun listSaved(context: Context): List<SavedDrawingPlan> {
        val directory = File(context.filesDir, SAVED_DIRECTORY)
        return directory.listFiles { file -> file.isFile && file.extension == "plan" }
            .orEmpty()
            .sortedByDescending(File::lastModified)
            .mapNotNull { file -> readSaved(file) }
    }

    fun readSaved(context: Context, id: String): SavedDrawingPlan? {
        if (!id.matches(Regex("[0-9a-fA-F-]{36}"))) return null
        return readSaved(File(File(context.filesDir, SAVED_DIRECTORY), "$id.plan"))
    }

    private fun readSaved(file: File): SavedDrawingPlan? = runCatching {
        DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
            require(input.readInt() == SAVED_FORMAT_VERSION) { "Formato de projeto incompatível." }
            val name = input.readUTF()
            val imageAspect = input.readFloat()
            require(imageAspect.isFinite() && imageAspect > 0f) { "Proporção de imagem inválida." }
            val strokeCount = input.readInt()
            require(strokeCount in 1..MAX_STROKES) { "Quantidade de traços inválida." }
            val strokes = List(strokeCount) {
                val pointCount = input.readInt()
                require(pointCount in 2..MAX_POINTS) { "Traço inválido." }
                TraceStroke(List(pointCount) {
                    TracePoint(input.readFloat(), input.readFloat())
                })
            }
            SavedDrawingPlan(file.nameWithoutExtension, name, imageAspect, strokes)
        }
    }.getOrNull()
}

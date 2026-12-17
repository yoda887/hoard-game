package com.example.game.gl

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedModelScreenshot(
    val displayName: String,
    val savedLocation: String,
    val bitmap: Bitmap,
    val poseLabel: String
)

/**
 * Zero-permission PNG screenshot saver for the temporary 3D Model Showcase.
 * Uses scoped MediaStore on Android 10+ (Pictures/Pastukh3D/) and app-scoped Pictures dir on older APIs.
 */
object ShowcaseScreenshotSaver {

    private const val ALBUM_FOLDER = "Pastukh3D"

    fun savePng(
        context: Context,
        bitmap: Bitmap,
        modelSlug: String,
        poseSlug: String
    ): Result<Pair<String, String>> = runCatching {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "${modelSlug}_${poseSlug}_${stamp}.png"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/$ALBUM_FOLDER"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert returned null")
            resolver.openOutputStream(uri)?.use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    "PNG compression failed"
                }
            } ?: error("Cannot open MediaStore output stream")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            fileName to "Pictures/$ALBUM_FOLDER/$fileName"
        } else {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            val albumDir = File(baseDir, ALBUM_FOLDER).apply { mkdirs() }
            val outFile = File(albumDir, fileName)
            FileOutputStream(outFile).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    "PNG compression failed"
                }
            }
            fileName to outFile.absolutePath
        }
    }

    /**
     * Combines 4 captured model angles (Front / Side / Back / 3/4) into one crisp 2x2 turnaround sheet PNG.
     */
    fun composeFourViewSheet(
        shots: List<Pair<String, Bitmap>>,
        modelTitle: String
    ): Bitmap {
        val first = shots.first().second
        val cellW = (first.width / 2).coerceIn(360, 720)
        val cellH = (first.height / 2).coerceIn(300, 540)
        val pad = 12
        val headerH = 48
        val totalW = cellW * 2 + pad * 3
        val totalH = cellH * 2 + pad * 3 + headerH

        val out = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(24, 30, 38))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(252, 236, 198)
            textSize = 26f
            isFakeBoldText = true
        }
        canvas.drawText("$modelTitle — 4 ракурса", pad.toFloat() + 6f, 34f, titlePaint)

        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 22, 16, 10)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 228, 130)
            textSize = 20f
            isFakeBoldText = true
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 240, 194, 88)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        shots.take(4).forEachIndexed { idx, (poseLabel, bmp) ->
            val col = idx % 2
            val row = idx / 2
            val left = pad + col * (cellW + pad)
            val top = headerH + pad + row * (cellH + pad)
            val dst = Rect(left, top, left + cellW, top + cellH)
            canvas.drawBitmap(bmp, null, dst, bmpPaint)
            canvas.drawRect(dst, borderPaint)

            val tw = labelPaint.measureText(poseLabel)
            canvas.drawRoundRect(
                left + 10f,
                top + 10f,
                left + 10f + tw + 20f,
                top + 42f,
                10f,
                10f,
                badgeBgPaint
            )
            canvas.drawText(poseLabel, left + 20f, top + 33f, labelPaint)
        }
        return out
    }
}

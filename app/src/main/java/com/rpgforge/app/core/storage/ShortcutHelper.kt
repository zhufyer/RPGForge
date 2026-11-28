package com.rpgforge.app.core.storage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.rpgforge.app.MainActivity
import com.rpgforge.app.core.model.GameEntry
import java.io.File
import kotlin.math.min

/**
 * Pins a real Android Home Screen shortcut for any RPG Maker game using the
 * game's own icon (or a clean pure-AMOLED badge fallback if no icon is defined).
 */
object ShortcutHelper {

    fun pinGameShortcut(context: Context, game: GameEntry): Result<String> {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return Result.failure(IllegalStateException("Your launcher does not support pinned home screen shortcuts."))
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_LAUNCH_GAME
            putExtra(MainActivity.EXTRA_LAUNCH_GAME_ID, game.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val iconBitmap = loadOrRenderShortcutBitmap(game)
        val iconCompat = IconCompat.createWithBitmap(iconBitmap)

        val shortcut = ShortcutInfoCompat.Builder(context, "rpgforge_game_${game.id}")
            .setShortLabel(game.title.take(24).ifBlank { "RPG Game" })
            .setLongLabel(game.title.ifBlank { "RPG Maker Game" })
            .setIcon(iconCompat)
            .setIntent(launchIntent)
            .build()

        val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        return if (requested) {
            Result.success("Shortcut for \"${game.title}\" sent to Home Screen")
        } else {
            Result.failure(IllegalStateException("Launcher declined pin shortcut request."))
        }
    }

    private fun loadOrRenderShortcutBitmap(game: GameEntry): Bitmap {
        val targetSize = 192
        val iconFile = game.coverImagePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
        if (iconFile != null) {
            val decoded = runCatching { BitmapFactory.decodeFile(iconFile.absolutePath) }.getOrNull()
            if (decoded != null) {
                return centerCropSquare(decoded, targetSize)
            }
        }
        return renderMonogramFallback(game.title, targetSize)
    }

    private fun centerCropSquare(src: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val minDim = min(src.width, src.height)
        val left = (src.width - minDim) / 2
        val top = (src.height - minDim) / 2
        val srcRect = Rect(left, top, left + minDim, top + minDim)
        val dstRect = Rect(0, 0, size, size)
        canvas.drawBitmap(src, srcRect, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun renderMonogramFallback(title: String, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A0A10") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D0BCFF")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        val rect = RectF(6f, 6f, size - 6f, size - 6f)
        canvas.drawRoundRect(rect, 38f, 38f, bgPaint)
        canvas.drawRoundRect(rect, 38f, 38f, borderPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EADDFF")
            textSize = 68f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val initials = title.trim().take(2).uppercase().ifBlank { "RG" }
        val y = size / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initials, size / 2f, y, textPaint)
        return out
    }
}

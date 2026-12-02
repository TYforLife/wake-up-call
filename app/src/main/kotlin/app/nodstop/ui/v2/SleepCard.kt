package app.nodstop.ui.v2

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import app.nodstop.R
import java.io.File
import java.io.IOException

/**
 * The sleep card (BACKLOG F47): this month's sleep on the bus as an image to share, in the app's black and white, with
 * the icon's pūkeko asleep above the words (docs/design/system/README.md "Brand"; Tae, 2026-12-02: "Add it").
 * Counts only, from [SleepCardText]: no map, stops or times. Shared only when you tap it, through the share sheet.
 */
object SleepCard {
    /** 4:5, the shape social apps show whole. */
    private const val W = 1080
    private const val H = 1350

    /** The bird: the launcher's own foreground, its middle two thirds (as a launcher shows it) in a [BIRD] px box. */
    private const val BIRD = 300

    fun draw(ctx: Context, ui: SleepCardUi): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        cv.drawColor(Color.BLACK)
        ctx.getDrawable(R.drawable.ic_launcher_foreground)?.let { bird ->
            val full = BIRD * 108 / 72
            val left = 70 - (full - BIRD) / 2
            val top = 90 - (full - BIRD) / 2
            bird.setBounds(left, top, left + full, top + full)
            bird.draw(cv)
        }
        fun paint(size: Float, colour: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; color = colour; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val left = 96f
        cv.drawText(ui.lead, left, 470f, paint(72f, Color.WHITE))
        cv.drawText(ui.big, left, 700f, paint(240f, Color.WHITE, bold = true))
        cv.drawText(ui.after, left, 800f, paint(72f, Color.WHITE))
        ui.small?.let { cv.drawText(it, left, 900f, paint(52f, Color.argb(160, 255, 255, 255))) }
        cv.drawText(Brand.NAME, left, H - 120f, paint(56f, Color.WHITE, bold = true))
        cv.drawText("Sleep on the bus. It wakes you before your stop.", left, H - 60f, paint(36f, Color.argb(160, 255, 255, 255)))
        return b
    }

    /** The card saved where the share sheet can read it, then the share sheet; null when it can't be written. */
    fun shareIntent(ctx: Context, ui: SleepCardUi): Intent? {
        val f = File(File(ctx.cacheDir, "share").apply { mkdirs() }, "sleep-card.png")
        try {
            f.outputStream().use { draw(ctx, ui).compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: IOException) {
            android.util.Log.w("Sleepers", "sleep card: not written", e)
            return null
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share your sleep")
    }
}

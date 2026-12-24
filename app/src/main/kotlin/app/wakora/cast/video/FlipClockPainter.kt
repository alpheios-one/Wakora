package app.wakora.cast.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Draws the flip clock shown on a cast device: two dark grey cards (hours and minutes) on black with
 * white digits, laid out like a smart display's own clock. When the minute changes, the old upper half falls over the hinge towards the viewer, in
 * perspective and slanted, slightly see-through while upright, and the new lower half lands.
 */
class FlipClockPainter(width: Int, private val height: Int, typeface: Typeface, videoRange: Boolean = true) {
  // Colours in video range (black 16, white 235) unless [videoRange] is false (a picture): the
  // encoder marks its output as full range, but a smart display ignores that and reads it as video
  // range, which turned the dark grey cards almost black (stream checked on 24.12.2026).
  private val background = tone(BACKGROUND, videoRange)
  private val top = tone(TOP, videoRange)
  private val bottom = tone(BOTTOM, videoRange)
  private val slit = tone(SLIT, videoRange)
  private val edge = tone(EDGE, videoRange)
  private val digit = tone(DIGIT, videoRange)
  // Sizes are given for a height of 720; measured on a smart display's own clock (photos of 24.12.2026).
  private val scale = height / 720f
  private val marginX = MARGIN_X * scale
  // Whole pixels: a card drawn half a pixel off is smeared over two rows, which dims the fine lines.
  private val marginTop = floor(MARGIN_TOP * scale + 0.001f)
  private val gap = max(2f, GAP * scale)
  private val radius = RADIUS * scale
  private val cardW = ((width - 2 * marginX - gap) / 2).toInt()
  private val cardH = (height - MARGIN_TOP * scale - MARGIN_BOTTOM * scale).toInt()
  private val half = cardH / 2
  private val cardX = floatArrayOf(floor(marginX + 0.001f), floor(marginX + cardW + gap + 0.001f))
  private val focal = PERSPECTIVE * half

  private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = digit
    this.typeface = typeface
    textAlign = Paint.Align.CENTER
    textScaleX = SCALE_X
    letterSpacing = LETTER_SPACING
    textSize = cardH * DIGIT_HEIGHT / DIGIT_EM
  }
  private val baseline: Float = Rect().let {
    digitPaint.getTextBounds("0123456789", 0, 10, it)
    cardH / 2f - it.exactCenterY() + DIGIT_DROP * scale
  }
  /** The lower edge: card colour at the sides, growing to its full light towards the middle. */
  private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    val n = EDGE_STOPS.size
    val colours = IntArray(2 * n); val positions = FloatArray(2 * n)
    for (i in 0 until n) {
      val at = (EDGE_STOPS[i] * scale / cardW).coerceAtMost(0.5f)
      val colour = mix(bottom, edge, EDGE_LIGHT[i])
      colours[i] = colour; positions[i] = at
      colours[2 * n - 1 - i] = colour; positions[2 * n - 1 - i] = 1f - at
    }
    shader = LinearGradient(0f, 0f, cardW.toFloat(), 0f, colours, positions, Shader.TileMode.CLAMP)
  }
  private val halves = HashMap<String, Pair<Bitmap, Bitmap>>()
  private val matrix = Matrix()
  private val src = floatArrayOf(0f, 0f, cardW.toFloat(), 0f, cardW.toFloat(), half.toFloat(), 0f, half.toFloat())
  private val dst = FloatArray(8)

  /** Upper and lower half of a card showing [text], rounded corners see-through. */
  private fun halvesOf(text: String): Pair<Bitmap, Bitmap> = halves.getOrPut(text) {
    if (halves.size > 6) halves.clear()
    val card = createBitmap(cardW, cardH)
    val c = Canvas(card)
    c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, cardW.toFloat(), cardH.toFloat()), radius, radius, Path.Direction.CW) })
    // The light lower edge of the card runs along the bottom and, narrowing, fades into the card in
    // the rounded corners, which makes the card look thick: the card's face lies on it, shorter by the edge.
    c.drawRect(0f, cardH - radius - EDGE_HEIGHT * scale, cardW.toFloat(), cardH.toFloat(), edgePaint)
    paint.color = bottom
    c.drawRoundRect(RectF(0f, 0f, cardW.toFloat(), cardH - EDGE_HEIGHT * scale), radius, radius, paint)
    paint.color = top
    c.drawRect(0f, 0f, cardW.toFloat(), half.toFloat(), paint)
    if (text.isNotEmpty()) c.drawText(text, cardW / 2f, baseline, digitPaint)
    // The slit between the two leaves.
    paint.color = slit
    c.drawRect(0f, half - 1f, cardW.toFloat(), half + 1f, paint)
    val pair = Bitmap.createBitmap(card, 0, 0, cardW, half) to Bitmap.createBitmap(card, 0, half, cardW, cardH - half)
    card.recycle()
    pair
  }

  /** Draws the digits for [now] ahead of time, so the change of the minute does not stutter. */
  fun prepare(now: ZonedDateTime) {
    val next = now.plusMinutes(1)
    halvesOf("%02d".format(next.hour))
    halvesOf("%02d".format(next.minute))
    halvesOf("")
  }

  fun draw(canvas: Canvas, now: ZonedDateTime) {
    canvas.drawColor(background)
    val second = now.second + now.nano / 1e9
    val hours = "%02d".format(now.hour)
    val minutes = "%02d".format(now.minute)
    val p = second / FLIP_SECONDS
    if (p < 1.0) {
      val before = now.withSecond(0).withNano(0).minusMinutes(1)
      val oldHours = "%02d".format(before.hour)
      drawCard(canvas, 0, hours, oldHours.takeIf { it != hours }, p)
      drawCard(canvas, 1, minutes, "%02d".format(before.minute), p)
    } else {
      drawCard(canvas, 0, hours, null, 1.0)
      drawCard(canvas, 1, minutes, null, 1.0)
    }
  }

  private fun drawCard(canvas: Canvas, index: Int, text: String, old: String?, p: Double) {
    val x = cardX[index]
    val y = marginTop
    val hinge = y + half
    val (newTop, newBottom) = halvesOf(text)
    paint.alpha = 255
    if (old == null) {
      canvas.drawBitmap(newTop, x, y, paint)
      canvas.drawBitmap(newBottom, x, hinge, paint)
      return
    }
    val (oldTop, oldBottom) = halvesOf(old)
    canvas.drawBitmap(newTop, x, y, paint)
    canvas.drawBitmap(oldBottom, x, hinge, paint)
    // The old lower half fades out (p 0.30 to 0.62), before the new leaf lands on it.
    var f = ((p - 0.30) / 0.32).coerceIn(0.0, 1.0)
    f = f * f * (3 - 2 * f)
    if (f > 0) {
      paint.alpha = (255 * f).toInt()
      canvas.drawBitmap(halvesOf("").second, x, hinge, paint)
      paint.alpha = 255
    }
    val phi = angle(p)
    if (phi < PI / 2) leaf(canvas, oldTop, phi, top = true, centerX = x + cardW / 2f, hinge = hinge)
    else leaf(canvas, newBottom, phi, top = false, centerX = x + cardW / 2f, hinge = hinge)
  }

  /** The leaf turned by [phi] (0 to pi) around the hinge, seen in perspective. */
  private fun leaf(canvas: Canvas, bitmap: Bitmap, phi: Double, top: Boolean, centerX: Float, hinge: Float) {
    val z = half * sin(phi)
    val sl = focal / (focal - z)
    val sr = focal / (focal - z * (1.0 + TILT))
    val yl = -half * cos(phi) * sl
    val yr = -half * cos(phi) * sr
    if (max(abs(yl), abs(yr)) < 1.0) return
    val hl = -cardW / 2.0
    val hr = cardW / 2.0
    val vx = -SKEW * cardW
    val shift = SHEAR * z
    val xl = vx + (hl - vx) * sl + shift
    val xr = vx + (hr - vx) * sr + shift
    if (top) {
      set(0, xl, yl); set(1, xr, yr); set(2, hr, 0.0); set(3, hl, 0.0)
    } else {
      set(0, hl, 0.0); set(1, hr, 0.0); set(2, xr, yr); set(3, xl, yl)
    }
    for (i in 0 until 4) {
      dst[2 * i] += centerX
      dst[2 * i + 1] += hinge
    }
    src[5] = bitmap.height.toFloat()
    src[7] = bitmap.height.toFloat()
    if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return
    // Shortly before and after upright the leaf is a little see-through.
    val d = (Math.toDegrees(phi) - 90.0) / LEAF_TRANSPARENT_WIDTH
    paint.alpha = (255 * (1.0 - LEAF_TRANSPARENT * exp(-d * d))).toInt().coerceIn(0, 255)
    canvas.drawBitmap(bitmap, matrix, paint)
    paint.alpha = 255
  }

  private fun set(i: Int, x: Double, y: Double) {
    dst[2 * i] = x.toFloat()
    dst[2 * i + 1] = y.toFloat()
  }

  companion object {
    // Colours as measured on a smart display at night: black, two dark greys, near white.
    private const val BACKGROUND = 0xFF000000.toInt()

    /** [a] and [b] mixed, [f] of the way from [a] to [b]. */
    private fun mix(a: Int, b: Int, f: Float): Int {
      fun ch(shift: Int) = (((a ushr shift) and 0xFF) + f * (((b ushr shift) and 0xFF) - ((a ushr shift) and 0xFF))).toInt() shl shift
      return 0xFF000000.toInt() or ch(16) or ch(8) or ch(0)
    }

    /** [color] squeezed into video range (each channel 16 to 235), or as it is. */
    fun tone(color: Int, videoRange: Boolean): Int {
      if (!videoRange) return color
      fun ch(shift: Int) = (16 + ((color ushr shift) and 0xFF) * 219 / 255) shl shift
      return (color and 0xFF000000.toInt()) or ch(16) or ch(8) or ch(0)
    }
    private const val TOP = 0xFF212428.toInt()
    private const val BOTTOM = 0xFF212428.toInt()
    private const val SLIT = 0xFF121316.toInt()
    private const val EDGE = 0xFF545C5C.toInt()
    private const val DIGIT = 0xFFFAFAFA.toInt()
    private const val MARGIN_X = 28.8f
    private const val MARGIN_TOP = 30.6f
    private const val MARGIN_BOTTOM = 26.4f
    private const val GAP = 28.8f
    private const val RADIUS = 14.4f
    private const val EDGE_HEIGHT = 2.4f
    /** Distance from the card's side and how much of the edge's light it has there, measured on close photos. */
    private val EDGE_STOPS = floatArrayOf(0f, 3.6f, 6f, 9.6f, 12f, 14.4f, 16.8f)
    private val EDGE_LIGHT = floatArrayOf(0f, 0.3f, 0.6f, 0.65f, 0.85f, 0.95f, 1f)
    /** Height of the digits as part of the card. */
    private const val DIGIT_HEIGHT = 0.42f
    /** Height of the digits of the clock font (res/font/wakora_clock_digits) as part of the font size. */
    private const val DIGIT_EM = 0.732f
    private const val SCALE_X = 1.04f
    /** The digits sit this much below the middle of the card, as on the display's own clock. */
    private const val DIGIT_DROP = 1.6f
    private const val LETTER_SPACING = -0.05f
    const val FLIP_SECONDS = 0.30
    private const val FALL = 0.33
    private const val SHEAR = 0.6
    private const val SKEW = 0.0
    private const val TILT = 0.0
    private const val PERSPECTIVE = 7.0
    private const val LEAF_TRANSPARENT = 0.5
    private const val LEAF_TRANSPARENT_WIDTH = 28.0

    /** Turn of the leaf over [p] (0 to 1): a fast, speeding fall, then a slow landing. */
    fun angle(p: Double): Double {
      val q = p.coerceIn(0.0, 1.0)
      if (q < FALL) {
        val a = q / FALL
        return PI / 2 * a * a
      }
      val a = (q - FALL) / (1.0 - FALL)
      return PI / 2 + PI / 2 * (1.0 - (1.0 - a).pow(1.7))
    }
  }
}

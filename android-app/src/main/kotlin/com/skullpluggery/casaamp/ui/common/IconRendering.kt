package com.skullpluggery.casaamp.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.caverock.androidsvg.RenderOptions
import com.caverock.androidsvg.SVG
import com.skullpluggery.casaamp.core.providers.ProviderIconRef
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/*
 * What drawing one icon may cost, in canvas operations and in time. AndroidSVG saves the canvas for every element it
 * renders, every mask and every pattern tile, and draws or clips each, so a document that repeats work through
 * references spends the operation budget however its loops run. The largest server icon has 190 elements, about 4
 * counted operations each (save, concat, clip or draw, a layer for a mask), so under 1,000 by that count (not
 * measured on a device); 100,000 is a hundredfold margin. What one operation costs is not counted, nor is the work
 * AndroidSVG does between them, so parsing and drawing together also have a deadline of 2 seconds.
 */
internal const val ICON_RENDER_BUDGET = 100_000
internal const val ICON_RENDER_DEADLINE_NANOS = 2_000_000_000L
internal const val MAX_ICON_RENDER_PX = 256
private const val DEFAULT_ICON_RENDER_PX = 64

class RenderBudgetExceededException(limit: Int) : IllegalStateException("An icon took more than $limit canvas operations")

class RenderDeadlineExceededException : IllegalStateException("An icon took longer than its deadline to draw")

internal class RenderBudget(
    private val limit: Int,
    private val deadlineNanos: Long = ICON_RENDER_DEADLINE_NANOS,
    private val clock: () -> Long = System::nanoTime,
) {
    private val started = clock()

    var spent = 0
        private set

    fun spend() {
        if (++spent > limit) throw RenderBudgetExceededException(limit)
        checkDeadline()
    }

    fun checkDeadline() {
        if (clock() - started > deadlineNanos) throw RenderDeadlineExceededException()
    }
}

@Suppress("DEPRECATION")
private class CountingCanvas(bitmap: Bitmap, private val budget: RenderBudget) : Canvas(bitmap) {
    override fun save(): Int {
        budget.spend()
        return super.save()
    }

    override fun saveLayer(bounds: RectF?, paint: Paint?, saveFlags: Int): Int {
        budget.spend()
        return super.saveLayer(bounds, paint, saveFlags)
    }

    override fun saveLayer(bounds: RectF?, paint: Paint?): Int {
        budget.spend()
        return super.saveLayer(bounds, paint)
    }

    override fun saveLayerAlpha(bounds: RectF?, alpha: Int, saveFlags: Int): Int {
        budget.spend()
        return super.saveLayerAlpha(bounds, alpha, saveFlags)
    }

    override fun saveLayerAlpha(bounds: RectF?, alpha: Int): Int {
        budget.spend()
        return super.saveLayerAlpha(bounds, alpha)
    }

    override fun concat(matrix: Matrix?) {
        budget.spend()
        super.concat(matrix)
    }

    override fun translate(dx: Float, dy: Float) {
        budget.spend()
        super.translate(dx, dy)
    }

    override fun clipPath(path: Path): Boolean {
        budget.spend()
        return super.clipPath(path)
    }

    override fun drawPath(path: Path, paint: Paint) {
        budget.spend()
        super.drawPath(path, paint)
    }

    override fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) {
        budget.spend()
        super.drawBitmap(bitmap, left, top, paint)
    }

    override fun drawColor(color: Int) {
        budget.spend()
        super.drawColor(color)
    }
}

/* The icon drawn square at the size it is shown, never larger, under the operation budget. */
internal fun renderSvgIcon(bytes: ByteArray, px: Int, budget: RenderBudget = RenderBudget(ICON_RENDER_BUDGET)): Bitmap {
    val side = px.coerceIn(1, MAX_ICON_RENDER_PX)
    val svg = SVG.getFromInputStream(ByteArrayInputStream(bytes))
    budget.checkDeadline()
    if (svg.documentViewBox == null && svg.documentWidth > 0 && svg.documentHeight > 0) {
        svg.setDocumentViewBox(0f, 0f, svg.documentWidth, svg.documentHeight)
    }
    svg.setDocumentWidth("100%")
    svg.setDocumentHeight("100%")
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    svg.renderToCanvas(CountingCanvas(bitmap, budget), RenderOptions().viewPort(0f, 0f, side.toFloat(), side.toFloat()))
    budget.checkDeadline()
    return bitmap
}

internal fun iconRenderPx(width: Int?, height: Int?): Int =
    listOfNotNull(width, height).filter { it > 0 }.minOrNull()?.coerceAtMost(MAX_ICON_RENDER_PX) ?: DEFAULT_ICON_RENDER_PX

/*
 * Icons that were refused or failed to draw, for the session: each new request for one shows the generic icon at once
 * instead of starting another costly attempt. Running out of memory or of time may be momentary, so an icon is given up
 * on for either only after a few times. Forgotten on sign-out with the decoded icons.
 */
internal class IconFailures(private val attempts: Int = MOMENTARY_ATTEMPTS) {
    private val failed: MutableSet<ProviderIconRef> = ConcurrentHashMap.newKeySet()
    private val momentary = ConcurrentHashMap<ProviderIconRef, Int>()

    operator fun contains(ref: ProviderIconRef) = ref in failed

    fun record(ref: ProviderIconRef, failure: Throwable) {
        val mayPass = failure is OutOfMemoryError || failure is RenderDeadlineExceededException
        if (!mayPass || momentary.merge(ref, 1, Int::plus)!! >= attempts) failed += ref
    }

    fun clear() {
        failed.clear()
        momentary.clear()
    }

    private companion object {
        const val MOMENTARY_ATTEMPTS = 3
    }
}

internal val FailedProviderIcons = IconFailures()

/* Checks and draws an icon once: any failure, the stack included, is recorded. */
internal fun <T> renderOnce(ref: ProviderIconRef, failures: IconFailures, acceptable: () -> Boolean, render: () -> T): T {
    if (ref in failures) throw NoProviderIconException(ref)
    return try {
        if (!acceptable()) throw NoProviderIconException(ref)
        render()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        failures.record(ref, e)
        throw NoProviderIconException(ref)
    }
}

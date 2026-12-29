package com.green.note.media

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import com.green.note.ui.GalleryFlightHost
import com.green.note.ui.GlassBackdropState
import java.lang.ref.WeakReference

internal fun galleryChromeAlpha(scrim: Float): Float {
    val t = (scrim / 0.6f).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

data class GalleryHeroSource internal constructor(
    val url: String,
    val bounds: Rect,
    val bitmap: Bitmap,
    val crop: Boolean,
    val cornerRadiusPx: Float? = null,
    val visible: Rect = bounds,
    val obscured: Float = 0f,
    val inWindow: Rect = visible,
    internal val placementKey: Any? = null,
    internal val host: GalleryFlightHost? = null,
)

internal data class GalleryHeroAnchor(
    val bounds: Rect,
    val visible: Rect,
    val obscured: Float = 0f,
    val inWindow: Rect = visible,
) {
    fun hostedClipTo(destination: Rect, fraction: Float): Rect = lerp(inWindow, destination, fraction)

    fun clipTo(destination: Rect, fraction: Float): Rect {
        val clip = lerp(visible, destination, fraction)
        if (obscured == 0f) return clip
        val imageTop = clip.top - obscured * (1f - fraction)
        val t = (fraction * 2f - 1f).coerceIn(0f, 1f)
        val edge = visible.top + minOf(0f, destination.top - visible.top) * t * t * (3f - 2f * t)
        return Rect(clip.left, maxOf(imageTop, edge).coerceAtMost(clip.bottom), clip.right, clip.bottom)
    }
}

internal fun galleryHeroAnchor(bounds: Rect, visible: Rect, header: Rect?): GalleryHeroAnchor? {
    if (bounds.isEmpty || visible.isEmpty) return null
    if (header == null || header.isEmpty || header.top > visible.top || header.bottom <= visible.top ||
        header.left >= visible.right || header.right <= visible.left
    ) return GalleryHeroAnchor(bounds, visible, inWindow = visible)
    if (header.bottom >= visible.bottom) return null
    return GalleryHeroAnchor(
        bounds,
        Rect(visible.left, header.bottom, visible.right, visible.bottom),
        header.bottom - visible.top,
        inWindow = visible,
    )
}

internal fun LayoutCoordinates.galleryScreenBounds(): Rect? {
    if (!isAttached) return null
    val screen = positionOnScreen().takeIf { it.isSpecified } ?: return null
    return Rect(screen, Size(size.width.toFloat(), size.height.toFloat()))
}

private fun LayoutCoordinates.visibleOnScreen(): Rect? {
    val bounds = galleryScreenBounds() ?: return null
    return boundsInWindow().translate(bounds.topLeft - positionInWindow())
}

// Only the source composition owns this object. The URL registry must not retain a page.
internal class GalleryHeroPlacement(val page: GlassBackdropState?, val host: GalleryFlightHost? = page?.flightHost) {
    val key = Any()
    var coordinates: LayoutCoordinates? = null
    var drawable: Drawable? = null

    fun anchor(): GalleryHeroAnchor? {
        val layout = coordinates ?: return null
        val bounds = layout.galleryScreenBounds() ?: return null
        val visible = layout.boundsInWindow().translate(bounds.topLeft - layout.positionInWindow())
        return galleryHeroAnchor(bounds, visible, page?.galleryHeader?.visibleOnScreen())
    }
}

// A retained page can still have visible coordinates behind the current route.
internal fun <T> Sequence<T>.singleGallerySource(page: Any?, owner: (T) -> Any?, visible: (T) -> Boolean): T? {
    if (page == null) return null
    return filter { owner(it) === page && visible(it) }.singleOrNull()
}

/** In-memory display references only; never persist screenshots or account-dependent imagery. */
object GalleryHeroRegistry {
    private data class Entry(val url: String, val bounds: Rect?, val placement: WeakReference<GalleryHeroPlacement>?,
        val drawable: WeakReference<Drawable>, val crop: Boolean, val time: Long, val cornerRadiusPx: Float?)
    private val entries = linkedMapOf<Any, Entry>()
    private var pressed: Entry? = null
    internal var hiddenKey by mutableStateOf<Any?>(null)
        private set
    private var hidePredicate by mutableStateOf<(() -> Boolean)?>(null)
    private var chromeAlphaSource by mutableStateOf<(() -> Float)?>(null)
    internal val chromeAlpha: Float
        get() = chromeAlphaSource?.invoke()?.coerceIn(0f, 1f) ?: 1f
    private var hidingOwner: Any? = null

    internal fun isHidden(key: Any): Boolean =
        hiddenKey === key && (hidePredicate?.invoke() ?: true)

    internal fun hide(owner: Any, key: Any?, alpha: () -> Float, active: () -> Boolean = { true }) {
        hidingOwner = owner
        if (hiddenKey !== key) hiddenKey = key
        if (chromeAlphaSource !== alpha) chromeAlphaSource = alpha
        if (hidePredicate !== active) hidePredicate = active
    }

    internal fun reveal(owner: Any) {
        if (hidingOwner === owner) {
            hidingOwner = null
            hiddenKey = null
            hidePredicate = null
            chromeAlphaSource = null
        }
    }

    @Synchronized fun record(url: String, bounds: Rect, drawable: Drawable, scale: ContentScale, cornerRadiusPx: Float? = null) {
        if (url.isEmpty() || bounds.width <= 0 || bounds.height <= 0) return
        put(url, bounds, null, drawable, scale, cornerRadiusPx)
    }
    @Synchronized internal fun record(url: String, placement: GalleryHeroPlacement, drawable: Drawable, scale: ContentScale, cornerRadiusPx: Float?) {
        if (url.isEmpty() || placement.coordinates?.isAttached != true) return
        put(url, null, placement, drawable, scale, cornerRadiusPx)
    }
    private fun put(url: String, bounds: Rect?, placement: GalleryHeroPlacement?, drawable: Drawable,
        scale: ContentScale, cornerRadiusPx: Float?) {
        // Distinct thumbnails may show the same URL. Never retain their layout or page as a map key.
        val key = placement?.key ?: url
        entries.remove(key)
        entries[key] = Entry(url, bounds, placement?.let { WeakReference(it) }, WeakReference(drawable), scale == ContentScale.Crop,
            System.currentTimeMillis(), cornerRadiusPx?.coerceAtLeast(0f))
        while (entries.size > 80) entries.remove(entries.keys.first())
    }
    @Synchronized internal fun claim(url: String, placement: GalleryHeroPlacement) {
        pressed = entries[placement.key]?.takeIf { it.url == url }
    }

    @Synchronized internal fun open(initialUrl: String): (String, Boolean) -> GalleryHeroSource? {
        val first = pressed?.takeIf { it.url == initialUrl } ?: entries[initialUrl]
        pressed = null
        return { url, initial -> source(url, initial, first) }
    }

    @Synchronized private fun source(url: String, initial: Boolean, first: Entry?): GalleryHeroSource? {
        val entry = if (initial) first?.takeIf { it.url == url } else {
            val page = first?.placement?.get()?.page
            entries.values.asSequence().filter { it.url == url }.singleGallerySource(
                page, owner = { it.placement?.get()?.page },
                visible = { it.drawable.get() != null && it.placement?.get()?.anchor() != null },
            )
        }
        if (entry == null || System.currentTimeMillis() - entry.time > 300000) return null
        val placement = entry.placement?.get()
        val anchor = entry.bounds?.let { GalleryHeroAnchor(it, it, inWindow = it) } ?: placement?.anchor() ?: return null
        val drawable = entry.drawable.get() ?: return null
        val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: drawableFrame(drawable) ?: return null
        if (bitmap.isRecycled) return null
        return GalleryHeroSource(
            url, anchor.bounds, bitmap, entry.crop, entry.cornerRadiusPx, anchor.visible, anchor.obscured,
            inWindow = anchor.inWindow, placementKey = placement?.key, host = placement?.host,
        )
    }
    @Synchronized fun clear() { entries.clear(); pressed = null; hidingOwner = null; hiddenKey = null; hidePredicate = null; chromeAlphaSource = null }

    // Animated Coil drawables have no BitmapDrawable backing. Capture only the currently
    // displayed frame for a flight, bounded to 1 MP; never decode the complete animation.
    private fun drawableFrame(drawable: Drawable): Bitmap? {
        val width = drawable.intrinsicWidth; val height = drawable.intrinsicHeight
        if (width <= 0 || height <= 0) return null
        val scale = minOf(1.0, 1024.0 / maxOf(width, height))
        val frame = Bitmap.createBitmap(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), Bitmap.Config.ARGB_8888)
        val before = android.graphics.Rect(drawable.bounds)
        return try {
            drawable.setBounds(0, 0, frame.width, frame.height)
            drawable.draw(android.graphics.Canvas(frame)); frame
        } catch (_: RuntimeException) { frame.recycle(); null }
        finally { drawable.bounds = before }
    }
}

internal fun galleryHeroProgress(routeProgress: Float, returning: Boolean, returnStart: Float): Float {
    val progress = routeProgress.coerceIn(0f, 1f)
    if (!returning) return FastOutSlowInEasing.transform(progress)
    val start = returnStart.coerceIn(0f, 1f)
    if (start == 0f) return 0f
    val elapsed = (1f - progress / start).coerceIn(0f, 1f)
    return FastOutSlowInEasing.transform(start) * (1f - FastOutSlowInEasing.transform(elapsed))
}

internal fun DrawScope.drawGalleryHeroFlight(
    source: GalleryHeroSource,
    viewport: Rect,
    screenOrigin: Offset,
    fraction: Float,
    original: Bitmap? = null,
    targetScale: Float = 1f,
    targetOffset: Offset = Offset.Zero,
    hosted: Boolean = false,
) {
    if (fraction <= 0f) return
    val bitmap = (original ?: source.bitmap).takeUnless { it.isRecycled } ?: return
    val width = bitmap.width.toFloat(); val height = bitmap.height.toFloat()
    val factor = minOf(viewport.width / width, viewport.height / height) * targetScale
    val target = Rect(
        viewport.left - screenOrigin.x + (viewport.width - width * factor) / 2 + targetOffset.x,
        viewport.top - screenOrigin.y + (viewport.height - height * factor) / 2 + targetOffset.y,
        viewport.left - screenOrigin.x + (viewport.width + width * factor) / 2 + targetOffset.x,
        viewport.top - screenOrigin.y + (viewport.height + height * factor) / 2 + targetOffset.y,
    )
    val sourceBounds = source.bounds.translate(-screenOrigin)
    val sourceFit = if (source.crop) maxOf(sourceBounds.width / width, sourceBounds.height / height)
        else minOf(sourceBounds.width / width, sourceBounds.height / height)
    val from = Rect(
        sourceBounds.center.x - width * sourceFit / 2, sourceBounds.center.y - height * sourceFit / 2,
        sourceBounds.center.x + width * sourceFit / 2, sourceBounds.center.y + height * sourceFit / 2,
    )
    val plane = lerp(from, target, fraction)
    val anchor = GalleryHeroAnchor(source.bounds, source.visible, source.obscured, source.inWindow)
    val frame = lerp(sourceBounds, viewport.translate(-screenOrigin), fraction)
    val clip = (if (hosted) anchor.hostedClipTo(viewport, fraction) else anchor.clipTo(viewport, fraction)).translate(-screenOrigin)
    if (clip.isEmpty) return
    val destination = android.graphics.RectF(plane.left, plane.top, plane.right, plane.bottom)
    val clippingBounds = android.graphics.RectF(frame.left, frame.top, frame.right, frame.bottom)
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.save()
        native.clipRect(clip.left, clip.top, clip.right, clip.bottom)
        val radius = (source.cornerRadiusPx ?: (8f * density)) * (1 - fraction)
        native.clipPath(android.graphics.Path().apply { addRoundRect(clippingBounds, radius, radius, android.graphics.Path.Direction.CW) })
        native.drawBitmap(bitmap, null, destination, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG))
        native.restore()
    }
}

/** The full bitmap plane and the clipping viewport travel independently, as in the Flutter Hero. */
@Composable
internal fun GalleryHeroFlight(
    source: GalleryHeroSource,
    viewport: Rect,
    progress: () -> Float,
    modifier: Modifier,
    original: Bitmap? = null,
    targetScale: Float = 1f,
    targetOffset: Offset = Offset.Zero,
    excludeRect: Rect? = null,
    hosted: Boolean = false,
) {
    Canvas(modifier) {
        if (excludeRect != null) {
            clipPath(Path().apply { addRect(excludeRect) }, ClipOp.Difference) {
                drawGalleryHeroFlight(source, viewport, viewport.topLeft, progress(), original, targetScale, targetOffset, hosted = hosted)
            }
        } else {
            drawGalleryHeroFlight(source, viewport, viewport.topLeft, progress(), original, targetScale, targetOffset, hosted = hosted)
        }
    }
}

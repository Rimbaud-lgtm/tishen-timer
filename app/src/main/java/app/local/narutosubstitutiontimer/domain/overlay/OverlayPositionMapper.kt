package app.local.narutosubstitutiontimer.domain.overlay

import kotlin.math.roundToInt

object OverlayPositionMapper {
    fun maxPositionX(viewport: OverlayViewport, overlaySize: OverlaySize): Int =
        (viewport.width - overlaySize.width).coerceAtLeast(0)

    fun maxPositionY(viewport: OverlayViewport, overlaySize: OverlaySize): Int =
        (viewport.height - overlaySize.height).coerceAtLeast(0)

    fun toPixels(
        position: NormalizedOverlayPosition,
        viewport: OverlayViewport,
        overlaySize: OverlaySize
    ): PixelOverlayPosition {
        val maxX = maxPositionX(viewport, overlaySize)
        val maxY = maxPositionY(viewport, overlaySize)
        val xFraction = boundedFraction(position.xFraction)
        val yFraction = boundedFraction(position.yFraction)
        return PixelOverlayPosition(
            x = (xFraction * maxX).roundToInt().coerceIn(0, maxX),
            y = (yFraction * maxY).roundToInt().coerceIn(0, maxY)
        )
    }

    fun toNormalized(
        position: PixelOverlayPosition,
        viewport: OverlayViewport,
        overlaySize: OverlaySize
    ): NormalizedOverlayPosition {
        val maxX = maxPositionX(viewport, overlaySize)
        val maxY = maxPositionY(viewport, overlaySize)
        return NormalizedOverlayPosition(
            xFraction = if (maxX > 0) position.x.coerceIn(0, maxX).toFloat() / maxX else 0f,
            yFraction = if (maxY > 0) position.y.coerceIn(0, maxY).toFloat() / maxY else 0f
        )
    }

    fun clamp(
        position: PixelOverlayPosition,
        viewport: OverlayViewport,
        overlaySize: OverlaySize
    ): PixelOverlayPosition = toPixels(
        toNormalized(position, viewport, overlaySize),
        viewport,
        overlaySize
    )

    fun snapNearEdges(
        position: PixelOverlayPosition,
        viewport: OverlayViewport,
        overlaySize: OverlaySize,
        edgeInsets: OverlayEdgeInsets
    ): PixelOverlayPosition {
        val clamped = clamp(position, viewport, overlaySize)
        val maxX = maxPositionX(viewport, overlaySize)
        val maxY = maxPositionY(viewport, overlaySize)
        val x = when {
            clamped.x <= edgeInsets.leftPx.coerceAtLeast(0) -> 0
            maxX - clamped.x <= edgeInsets.rightPx.coerceAtLeast(0) -> maxX
            else -> clamped.x
        }
        val y = when {
            clamped.y <= edgeInsets.topPx.coerceAtLeast(0) -> 0
            maxY - clamped.y <= edgeInsets.bottomPx.coerceAtLeast(0) -> maxY
            else -> clamped.y
        }
        return PixelOverlayPosition(x, y)
    }
    private fun boundedFraction(value: Float): Float =
        if (value.isNaN()) 0f else value.coerceIn(0f, 1f)
}
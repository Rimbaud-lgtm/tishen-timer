package app.local.narutosubstitutiontimer.domain.overlay

data class NormalizedOverlayPosition(
    val xFraction: Float,
    val yFraction: Float
)

data class PixelOverlayPosition(
    val x: Int,
    val y: Int
)
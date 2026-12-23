package app.local.narutosubstitutiontimer.domain.overlay

data class OverlayViewport(
    val width: Int,
    val height: Int
)

data class OverlaySize(
    val width: Int,
    val height: Int
)

data class OverlayEdgeInsets(
    val leftPx: Int = 0,
    val topPx: Int = 0,
    val rightPx: Int = 0,
    val bottomPx: Int = 0
) {
    companion object {
        val NONE = OverlayEdgeInsets()
    }
}
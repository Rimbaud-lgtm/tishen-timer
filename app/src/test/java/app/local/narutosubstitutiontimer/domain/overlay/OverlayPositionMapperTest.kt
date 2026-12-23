package app.local.narutosubstitutiontimer.domain.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPositionMapperTest {
    @Test
    fun zeroFractionsMapToTopLeft() {
        val pixels = OverlayPositionMapper.toPixels(
            NormalizedOverlayPosition(0f, 0f),
            OverlayViewport(1080, 2400),
            OverlaySize(100, 50)
        )

        assertEquals(PixelOverlayPosition(0, 0), pixels)
    }

    @Test
    fun oneFractionsMapToBottomRightUsingActualOverlaySize() {
        val viewport = OverlayViewport(1080, 2400)
        val size = OverlaySize(100, 50)

        val pixels = OverlayPositionMapper.toPixels(
            NormalizedOverlayPosition(1f, 1f),
            viewport,
            size
        )

        assertEquals(PixelOverlayPosition(980, 2350), pixels)
    }

    @Test
    fun edgeMappingUsesEachActualOverlaySize() {
        val viewport = OverlayViewport(1080, 2400)
        val small = OverlayPositionMapper.toPixels(
            NormalizedOverlayPosition(1f, 1f),
            viewport,
            OverlaySize(100, 50)
        )
        val large = OverlayPositionMapper.toPixels(
            NormalizedOverlayPosition(1f, 1f),
            viewport,
            OverlaySize(300, 100)
        )

        assertEquals(PixelOverlayPosition(980, 2350), small)
        assertEquals(PixelOverlayPosition(780, 2300), large)
    }

    @Test
    fun portraitLandscapePortraitDoesNotAccumulateDrift() {
        val portraitViewport = OverlayViewport(1080, 2400)
        val landscapeViewport = OverlayViewport(2400, 1080)
        val portraitSize = OverlaySize(300, 100)
        val landscapeSize = OverlaySize(90, 50)
        val portrait = NormalizedOverlayPosition(0.82f, 0.12f)
        val landscape = NormalizedOverlayPosition(0.65f, 0.05f)
        val expectedPortrait =
            OverlayPositionMapper.toPixels(portrait, portraitViewport, portraitSize)
        val expectedLandscape =
            OverlayPositionMapper.toPixels(landscape, landscapeViewport, landscapeSize)

        repeat(100) {
            assertEquals(
                expectedPortrait,
                OverlayPositionMapper.toPixels(portrait, portraitViewport, portraitSize)
            )
            assertEquals(
                expectedLandscape,
                OverlayPositionMapper.toPixels(landscape, landscapeViewport, landscapeSize)
            )
        }
    }

    @Test
    fun bothEditAndLockedSizesCanStayAtTheRightEdge() {
        val viewport = OverlayViewport(2400, 1080)
        val rightEdge = NormalizedOverlayPosition(1f, 0.5f)
        val editPixels = OverlayPositionMapper.toPixels(rightEdge, viewport, OverlaySize(300, 100))
        val lockedPixels = OverlayPositionMapper.toPixels(rightEdge, viewport, OverlaySize(90, 50))

        assertEquals(OverlayPositionMapper.maxPositionX(viewport, OverlaySize(300, 100)), editPixels.x)
        assertEquals(OverlayPositionMapper.maxPositionX(viewport, OverlaySize(90, 50)), lockedPixels.x)
        assertEquals(viewport.width, editPixels.x + 300)
        assertEquals(viewport.width, lockedPixels.x + 90)
    }

    @Test
    fun fractionsOutsideUnitRangeAreClamped() {
        val pixels = OverlayPositionMapper.toPixels(
            NormalizedOverlayPosition(-0.5f, 2f),
            OverlayViewport(500, 400),
            OverlaySize(100, 80)
        )

        assertEquals(PixelOverlayPosition(0, 320), pixels)
    }

    @Test
    fun pixelPositionIsClampedBeforeSavingFraction() {
        val normalized = OverlayPositionMapper.toNormalized(
            PixelOverlayPosition(x = 900, y = -10),
            OverlayViewport(500, 400),
            OverlaySize(100, 80)
        )

        assertEquals(1f, normalized.xFraction, 0f)
        assertEquals(0f, normalized.yFraction, 0f)
    }

    @Test
    fun zeroMovableRangeDoesNotDivideByZero() {
        val viewport = OverlayViewport(100, 50)
        val size = OverlaySize(120, 80)

        val normalized = OverlayPositionMapper.toNormalized(
            PixelOverlayPosition(25, 10),
            viewport,
            size
        )
        val pixels = OverlayPositionMapper.toPixels(
            NormalizedOverlayPosition(1f, 1f),
            viewport,
            size
        )

        assertEquals(NormalizedOverlayPosition(0f, 0f), normalized)
        assertEquals(PixelOverlayPosition(0, 0), pixels)
    }

    @Test
    fun conversionRoundTripHasOnlyPixelRoundingError() {
        val viewport = OverlayViewport(1080, 2400)
        val size = OverlaySize(167, 113)
        val original = NormalizedOverlayPosition(0.37f, 0.61f)

        val pixel = OverlayPositionMapper.toPixels(original, viewport, size)
        val restored = OverlayPositionMapper.toNormalized(pixel, viewport, size)

        assertTrue(kotlin.math.abs(original.xFraction - restored.xFraction) < 0.002f)
        assertTrue(kotlin.math.abs(original.yFraction - restored.yFraction) < 0.002f)
    }

    @Test
    fun positionsWithinSystemGestureInsetsSnapToViewportEdges() {
        val viewport = OverlayViewport(1080, 2400)
        val size = OverlaySize(100, 50)
        val insets = OverlayEdgeInsets(leftPx = 24, topPx = 30, rightPx = 24, bottomPx = 30)

        assertEquals(
            PixelOverlayPosition(0, 0),
            OverlayPositionMapper.snapNearEdges(
                PixelOverlayPosition(8, 12), viewport, size, insets
            )
        )
        assertEquals(
            PixelOverlayPosition(980, 2350),
            OverlayPositionMapper.snapNearEdges(
                PixelOverlayPosition(970, 2328), viewport, size, insets
            )
        )
    }

    @Test
    fun positionsOutsideSystemGestureInsetsKeepTheirCoordinates() {
        val viewport = OverlayViewport(1080, 2400)
        val size = OverlaySize(100, 50)

        assertEquals(
            PixelOverlayPosition(40, 100),
            OverlayPositionMapper.snapNearEdges(
                PixelOverlayPosition(40, 100),
                viewport,
                size,
                OverlayEdgeInsets(leftPx = 24, topPx = 30, rightPx = 24, bottomPx = 30)
            )
        )
    }
}
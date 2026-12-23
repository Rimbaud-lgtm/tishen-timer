package app.local.narutosubstitutiontimer.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DuelEngineTest {
    private fun ready(left: Int = 2, right: Int = 2, hud: Hud = Hud(1592, 720)) = Match(hud).apply {
        hud.beans = intArrayOf(left, right)
        play(1_500)
        assertEquals(left, beans(Side.LEFT))
        assertEquals(right, beans(Side.RIGHT))
    }

    @Test fun findsTheStripOnEveryScreenShapeWithoutCalibration() {
        for ((w, h) in listOf(1592 to 720, 1600 to 720, 1280 to 720, 1152 to 720, 960 to 720, 1740 to 720, 1200 to 540)) {
            for (edge in listOf(.09f, .1137f, .1325f, .16f)) for (y in listOf(.091f, .111f, .135f, .16f)) {
                val hud = Hud(w, h).apply { this.edge = edge * w; this.y = floatArrayOf(y * h, y * h) }
                hud.beans = intArrayOf(3, 1)
                val m = Match(hud).play(1_500)
                val what = "$w x $h edge=$edge y=$y"
                assertEquals(what, 3, m.beans(Side.LEFT))
                assertEquals(what, 1, m.beans(Side.RIGHT))
                val place = m.engine.place(Side.RIGHT)!!
                assertTrue(what, abs(place.x - hud.x(Side.RIGHT, 0)) < .15f * hud.spacing && abs(place.y - y * h) < .15f * hud.spacing)
            }
        }
    }

    @Test fun everySingleBeanSpentStartsTheCountdownOfThatSideOnly() {
        for (side in Side.entries) for (from in 1..4) {
            val m = ready(if (side == Side.LEFT) from else 2, if (side == Side.RIGHT) from else 2)
            val spentAt = m.now
            m.hud.beans[side.ordinal]--
            m.play(500)
            assertEquals("$side $from", listOf(side), m.events.map { it.side })
            assertEquals("$side $from", from to from - 1, m.events[0].let { it.from to it.to })
            assertTrue(abs(m.events[0].atMs - spentAt) <= 60)
            assertNotNull(m.remaining(side))
            assertNull(m.remaining(side.opposite))
        }
    }

    @Test fun aSubstitutionHiddenByAnEffectIsStillCounted() {
        for (cover in listOf(0xffffff, 0xd8d8d0, 0xffd020, 0x101010)) for (covered in listOf(200L, 400L, 700L, 1_200L, 2_000L)) for (from in 1..4) {
            val m = ready(right = from)
            m.hud.cover = cover
            m.hud.covered = mapOf(Side.RIGHT to 0..3)
            val hiddenAt = m.now
            m.play(covered / 2)
            m.hud.beans[1]--
            m.play(covered - covered / 2)
            m.hud.covered = emptyMap()
            m.play(600)
            val what = "colour ${cover.toString(16)}, $covered ms, from $from"
            assertEquals(what, 1, m.events.size)
            // When the drop itself was hidden, count from the start of the gap and say so.
            assertTrue(what, m.events[0].atMs in hiddenAt - 60..hiddenAt + covered + 60)
            if (covered >= 400) assertTrue(what, m.events[0].uncertainMs > 0)
        }
    }

    @Test fun halfTheStripIsEnoughToKeepTrackOfTheRest() {
        val m = ready(right = 3)
        m.hud.covered = mapOf(Side.RIGHT to 0..0)
        m.play(6_000)
        assertEquals(3, m.beans(Side.RIGHT))
        m.hud.beans[1] = 2
        m.play(500)
        assertEquals(1, m.events.size)
        assertEquals(0L, m.events[0].uncertainMs)
    }

    @Test fun coveringAndUncoveringWithoutADropNeverCounts() {
        val m = ready(4, 3)
        val covers = listOf(0xffffff, 0xffd020, 0xff6020, 0x80c0ff, 0x101010, 0x707070, 0x1c335f, 0x1a8088)
        for (cover in covers) for (slots in listOf(0..3, 0..1, 2..3, 0..0, 3..3)) for (ms in listOf(60L, 180L, 600L, 1_500L)) {
            m.hud.cover = cover
            m.hud.covered = mapOf(Side.LEFT to slots, Side.RIGHT to slots)
            m.play(ms)
            m.hud.covered = emptyMap()
            m.play(300)
        }
        assertEquals(emptyList<Substitution>(), m.events)
        assertEquals(4, m.beans(Side.LEFT))
        assertEquals(3, m.beans(Side.RIGHT))
    }

    @Test fun ultimatesDoNotCountEvenWhenBeansDrainOneByOne() {
        for (step in listOf(0L, 60L, 120L, 180L)) {
            val m = ready(right = 4)
            for (n in 3 downTo 0) {
                m.hud.beans[1] = n
                if (step > 0) m.play(step)
            }
            m.play(1_000)
            assertEquals("step $step", 0, m.events.size)
            assertEquals(0, m.beans(Side.RIGHT))
        }
    }

    @Test fun gainingBeansDoesNotCountAndTheNextDropDoes() {
        val m = ready(right = 1)
        m.hud.beans[1] = 2; m.play(800)
        m.hud.beans[1] = 3; m.play(800)
        assertEquals(0, m.events.size)
        m.hud.beans[1] = 2; m.play(500)
        assertEquals(1, m.events.size)
    }

    @Test fun aSecondSubstitutionRestartsTheCountdown() {
        val m = ready(right = 4)
        m.hud.beans[1] = 3; m.play(5_000)
        assertTrue(m.remaining(Side.RIGHT)!! < 10_100)
        m.hud.beans[1] = 2; m.play(500)
        assertEquals(2, m.events.size)
        assertTrue(m.remaining(Side.RIGHT)!! > 14_000)
    }

    @Test fun aBriefFlickerDoesNotCount() {
        val m = ready(right = 3)
        repeat(20) {
            m.hud.beans[1] = 2; m.play(120)
            m.hud.beans[1] = 3; m.play(500)
        }
        assertEquals(0, m.events.size)
    }

    @Test fun theCountdownEndsFifteenSecondsAfterTheDrop() {
        val m = ready(right = 2)
        val spentAt = m.now
        m.hud.beans[1] = 1
        m.play(14_900)
        assertNotNull(m.remaining(Side.RIGHT))
        m.play(200)
        assertNull(m.remaining(Side.RIGHT))
        assertTrue(m.now - spentAt in 15_000..15_200)
    }

    @Test fun followsAStripThatAnEnergyBarPushesDown() {
        val m = ready(right = 3)
        m.hud.y[1] += .0185f * m.hud.height
        m.play(1_000)
        assertEquals(3, m.beans(Side.RIGHT))
        m.hud.beans[1] = 2
        m.play(500)
        assertEquals(1, m.events.size)
    }

    @Test fun aLongAbsenceForgetsTheOldCountInsteadOfGuessing() {
        val m = ready(3, 3)
        m.hud.hudVisible = false
        m.play(5_000)
        m.hud.hudVisible = true
        m.hud.beans = intArrayOf(2, 2)
        m.play(1_500)
        assertEquals(0, m.events.size)
        assertEquals(2, m.beans(Side.RIGHT))
    }

    @Test fun aNewRoundClearsTheOldCountdown() {
        val m = ready(right = 2)
        m.hud.beans[1] = 1
        m.play(1_000)
        assertNotNull(m.remaining(Side.RIGHT))
        m.hud.clockShowsSixty = true
        m.play(1_000)
        assertNull(m.remaining(Side.RIGHT))
        m.hud.clockShowsSixty = false
        m.hud.beans[1] = 0
        m.play(1_000)
        assertNotNull(m.remaining(Side.RIGHT))
    }

    @Test fun readsColoursOtherThanBlueAndGold() {
        for (colour in listOf(Hud.Colour.RED, Hud.Colour.PURPLE)) {
            val m = ready(right = 3, hud = Hud(1592, 720).apply { this.colour = colour })
            m.hud.beans[1] = 2
            m.play(500)
            assertEquals("$colour", 1, m.events.size)
        }
    }

    @Test fun sixBeanNinjasCountToo() {
        val hud = Hud(1592, 720).apply { slots = intArrayOf(4, 6); beans = intArrayOf(2, 6) }
        val m = Match(hud).play(2_500)
        assertEquals(6, m.beans(Side.RIGHT))
        for (n in 5 downTo 4) {
            hud.beans[1] = n
            m.play(1_500)
        }
        assertEquals(listOf(6 to 5, 5 to 4), m.events.map { it.from to it.to })
    }

    @Test fun bothSidesAreFoundEvenOnASlowPhone() {
        val m = Match(Hud(1592, 720).apply { beans = intArrayOf(3, 1) }).play(3_000, stepMs = 250)
        assertEquals(3, m.beans(Side.LEFT))
        assertEquals(1, m.beans(Side.RIGHT))
    }

    @Test fun aMatchSeenOnlyOnceDoesNotBlockTheSearch() {
        val locator = StripLocator(Side.RIGHT)
        fun hud(scale: Float) = Hud(1560, 720).apply { spacing *= scale }
        // Wait until the search tries the small size and gets its first, never confirmed, match there.
        val small = hud(.94f)
        while (locator.size != 1) locator.search(Frame(ByteArray(1560 * 720 * 4), 1560, 720, 1560 * 4))
        assertNull(locator.search(small.frame()))
        val real = hud(1.05f)
        assertTrue((1..9).any { locator.search(real.frame()) != null })
    }

    @Test fun aStillScreenKeepsTheCount() {
        val m = ready(right = 3)
        repeat(100) { assertEquals(0, m.engine.unchanged(m.now + it * 60L).size) }
        assertEquals(3, m.engine.side(Side.RIGHT, m.now + 6_000).beans)
    }

    @Test fun portraitFramesAndRotationAreHarmless() {
        val m = ready(right = 3)
        val portrait = Frame(ByteArray(720 * 1592 * 4), 720, 1592, 720 * 4)
        repeat(20) { assertEquals(0, m.engine.process(portrait, m.now + it * 60L).size) }
    }

    @Test fun manualStartAndClear() {
        val engine = DuelEngine(cooldownMs = 10_000)
        engine.startManually(Side.LEFT, 1_000)
        assertEquals(11_000L, engine.side(Side.LEFT, 2_000).readyAtMs)
        assertNull(engine.side(Side.LEFT, 11_000).readyAtMs)
        engine.startManually(Side.LEFT, 12_000)
        engine.clear(Side.LEFT)
        assertNull(engine.side(Side.LEFT, 12_100).readyAtMs)
    }
}

package com.tonic.core.curriculum.generators

import com.tonic.core.model.ids.SkillIds
import com.tonic.core.model.items.DifficultyAxis
import com.tonic.core.model.rhythm.Meter
import com.tonic.core.model.rhythm.RhythmFigure
import com.tonic.core.model.rhythm.RhythmQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Stage 4.6 — compound meter, and the `M3.DOWNBEAT` defect it fixes.
 *
 * `M3.DOWNBEAT` shipped at Stage 4.4 unanswerable: plain identical beats, the metronome's downbeat
 * accent removed because the accent would be the answer, and a rotation drawn by the generator that
 * never reached the audio. The learner heard N indistinguishable beats and the recorded answer
 * described a rotation nobody had heard. What these assert is that the sound now carries the
 * information the question asks for.
 */
class M3CompoundAndDownbeatTest {
    private fun axes(
        length: Int = 1,
        density: Int = 2,
    ) = mapOf(
        DifficultyAxis.PATTERN_LENGTH to length,
        DifficultyAxis.RHYTHMIC_DENSITY to density,
        DifficultyAxis.METRONOME_FADE to 0,
        DifficultyAxis.TEMPO_DEVIATION to 0,
        DifficultyAxis.TIMING_TOLERANCE to 0,
        DifficultyAxis.TIMBRE_VARIETY to 0,
    )

    @Test
    fun `a downbeat item's bar shape repeats, so there is something to hear it by`() {
        // The information the question needs: the bar's figure comes round once a bar. Without it
        // there is nothing to find, which is what was wrong before.
        for (seed in 1L..40L) {
            val item = M3ItemGenerator.generate(SkillIds.M3_DOWNBEAT, axes(length = 1), seed)
            val perBar = item.meter.ticksPerBar
            val bars = item.pattern.bars
            if (bars < 2) continue

            val byBar =
                (0 until bars).map { bar ->
                    item.pattern.onsetTicks
                        .filter { it / perBar == bar }
                        .map { it % perBar }
                        .toSet()
                }
            assertEquals(
                1,
                byBar.toSet().size,
                "every bar must sound the same figure, or there is no period to find: $byBar",
            )
        }
    }

    @Test
    fun `the answer can be worked out from what is heard, at every length`() {
        // Works the answer out the way a listener would, from the onsets alone: the sound left to ring
        // the longest is "one". It used to be undecidable - in three-beat bars the off-beat sound
        // landed on a beat and could make the bar uniform, one bar never came round to compare, and
        // nothing about the figure said which of its beats came first.
        for (length in DifficultyAxis.PATTERN_LENGTH.levelRange) {
            for (seed in 1L..200L) {
                val item = M3ItemGenerator.generate(SkillIds.M3_DOWNBEAT, axes(length = length), seed)
                val at = "length $length seed $seed"
                assertTrue(item.pattern.bars >= 2, "$at: the bar must come round to be found")
                assertEquals(0, item.pattern.onsetTicks.first(), "$at: beat one of the audio must be audible")

                val perBar = item.meter.ticksPerBar
                val bar = item.pattern.onsetTicks.filter { it < perBar }
                val spaces = bar.zip(bar.drop(1) + (bar.first() + perBar)) { from, to -> to - from }
                val longest = spaces.max()
                assertEquals(1, spaces.count { it == longest }, "$at: two sounds tie for one: $bar")

                val heardAsOne = bar[spaces.indexOf(longest)]
                val question = item.question as RhythmQuestion.WhichBeatIsOne
                assertEquals(0, heardAsOne % Meter.TICKS_PER_BEAT, "$at: one must fall on a beat")
                assertEquals(question.downbeatPosition, heardAsOne / Meter.TICKS_PER_BEAT + 1, at)
            }
        }
    }

    @Test
    fun `the metronome under a downbeat item says nothing about the bar`() {
        // At L2 it clicked bar starts of a pattern that had been shifted off them, so the clicks named
        // the wrong beat. Any click pattern that is not simply every beat is a statement about the bar.
        for (fade in DifficultyAxis.METRONOME_FADE.levelRange) {
            for (seed in 1L..20L) {
                val item =
                    M3ItemGenerator.generate(
                        SkillIds.M3_DOWNBEAT,
                        axes() + (DifficultyAxis.METRONOME_FADE to fade),
                        seed,
                    )
                val beats = (0 until item.pattern.totalTicks step Meter.TICKS_PER_BEAT).toList()
                val clicked =
                    item.metronomePlan.underPattern
                        .map { it.tick }
                        .filter { it % Meter.TICKS_PER_BEAT == 0 }
                assertEquals(if (fade < 4) beats else emptyList(), clicked, "fade $fade seed $seed")
                // Two at every level: enough to say how fast the beat is, too few to imply a bar.
                assertEquals(2, item.metronomePlan.countIn.size, "fade $fade seed $seed")
            }
        }
    }

    @Test
    fun `a downbeat item is not always answered with the first beat`() {
        // A node whose answer is never anything but 1 teaches "always press 1". The rotation is drawn
        // from the seed and is sometimes zero, which is a real case rather than one to exclude.
        val answers =
            (1L..60L).map { seed ->
                val item = M3ItemGenerator.generate(SkillIds.M3_DOWNBEAT, axes(length = 2), seed)
                (item.question as RhythmQuestion.WhichBeatIsOne).downbeatPosition
            }
        assertTrue(answers.toSet().size > 1, "the answer never moved: ${answers.toSet()}")
    }

    @Test
    fun `a compound item divides the beat in three, and names it ta-ki-da`() {
        // §3.1's case for Takadimi, as a property of the generated item: three equal parts of one
        // beat, named by syllables that describe the beat rather than a note value.
        val item = M3ItemGenerator.generate(SkillIds.M3_COMPOUND, axes(), seed = 7L)
        assertTrue(item.meter.isCompound, "M3.COMPOUND must be in a compound meter")

        val figures =
            (0 until item.pattern.bars * item.meter.beatsPerBar)
                .map { RhythmFigure.signatureAt(item.pattern, it) }
                .toSet()
        assertTrue(
            figures.any { it == "ta-ki-da" },
            "a compound item should somewhere fill a beat in three, got $figures",
        )
        assertTrue(
            figures.all { it == "ta" || it == "ta-ki-da" || it == RhythmFigure.SILENT },
            "no figure outside the node's alphabet: $figures",
        )
    }

    @Test
    fun `every onset lands on a whole tick in compound meter`() {
        // The determinism requirement, at the division that would break it. A third of a beat is not
        // representable as a Double; twelve ticks to the beat makes it exact.
        for (seed in 1L..30L) {
            val item = M3ItemGenerator.generate(SkillIds.M3_COMPOUND, axes(length = 3), seed)
            val step = Meter.TICKS_PER_BEAT / Meter.COMPOUND
            assertTrue(
                item.pattern.onsetTicks.all { it % step == 0 },
                "an onset fell between ticks at seed $seed: ${item.pattern.onsetTicks}",
            )
        }
    }

    @Test
    fun `compound and downbeat items are deterministic`() {
        // CLAUDE.md §5, non-negotiable: same seed, same item.
        for (skill in listOf(SkillIds.M3_COMPOUND, SkillIds.M3_DOWNBEAT)) {
            for (seed in 1L..20L) {
                assertEquals(
                    M3ItemGenerator.generate(skill, axes(length = 2), seed),
                    M3ItemGenerator.generate(skill, axes(length = 2), seed),
                    "$skill at seed $seed",
                )
            }
        }
    }
}

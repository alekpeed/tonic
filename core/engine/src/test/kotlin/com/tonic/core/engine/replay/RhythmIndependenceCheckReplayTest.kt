package com.tonic.core.engine.replay

import com.tonic.core.curriculum.graph.SkillGraph
import com.tonic.core.model.attempts.Attempt
import com.tonic.core.model.ids.SkillIds
import com.tonic.core.model.items.DifficultyAxis
import com.tonic.core.model.rhythm.MetronomeFadeLevel
import com.tonic.core.model.state.MasteryState
import com.tonic.core.model.state.SkillState
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * `M3.INDEPENDENCE_CHECK` as a learner lives it: thirty items, pass or fail, and a way back after failing.
 *
 * Each answer is recorded at the level the node was at when its item was built, which is what the
 * practice loop does, so the fade a retake is taken at comes out of the replay rather than being assumed.
 */
class RhythmIndependenceCheckReplayTest {
    private val skill = SkillIds.M3_INDEPENDENCE_CHECK

    private fun attempt(
        index: Int,
        correct: Boolean,
        fade: Int,
    ) = Attempt(
        skillId = skill,
        sessionId = 1L,
        itemSeed = index.toLong(),
        axisLevels = DifficultyAxis.RHYTHM_AXES.associateWith { 0 } + (DifficultyAxis.METRONOME_FADE to fade),
        targetLabel = "TAPPED",
        responseLabel = "TAPPED",
        correct = correct,
        latencyMs = 0L,
        replayCount = 0,
        keyPitchClass = 0,
        targetMidi = 0,
        timbreId = "PURE",
        cadenceFadeLevel = 0,
        timestamp = Instant.EPOCH.plusSeconds(index.toLong()),
    )

    private fun play(answers: List<Boolean>): SkillState {
        val log = mutableListOf<Attempt>()
        var levels = SkillGraph.itemAxisLevelsFor(skill, emptyMap())
        for ((index, correct) in answers.withIndex()) {
            log += attempt(index, correct, levels.getValue(DifficultyAxis.METRONOME_FADE))
            levels = SkillStateReducer.replay(skill, log).axisLevels
        }
        return SkillStateReducer.replay(skill, log)
    }

    private fun answers(
        right: Int,
        wrong: Int,
    ) = List(wrong) { false } + List(right) { true }

    private fun SkillState.fade() = axisLevels[DifficultyAxis.METRONOME_FADE]

    @Test
    fun `the check opens at its own level and passes on thirty good answers`() {
        val state = play(answers(right = 26, wrong = 4))
        assertEquals(MasteryState.MASTERED, state.masteryState)
        assertEquals(MetronomeFadeLevel.INDEPENDENCE_CHECK_LEVEL, state.fade())
    }

    @Test
    fun `failing the thirty lowers the fade one level and does not pass`() {
        val state = play(answers(right = 25, wrong = 5))
        assertEquals(MasteryState.IN_PROGRESS, state.masteryState)
        assertEquals(5, state.fade())
    }

    @Test
    fun `it is a block, not the best thirty in a row`() {
        // Five early misses fail the block however well it ends. A rolling window would have forgotten
        // them one answer at a time and passed on the thirty-first.
        val state = play(answers(right = 26, wrong = 5))
        assertEquals(MasteryState.IN_PROGRESS, state.masteryState)
    }

    @Test
    fun `two right answers in practice reopen the check, and a fresh thirty can pass it`() {
        val failed = answers(right = 25, wrong = 5)
        val reopened = play(failed + List(2) { true })
        assertEquals(MetronomeFadeLevel.INDEPENDENCE_CHECK_LEVEL, reopened.fade())
        assertEquals(MasteryState.IN_PROGRESS, reopened.masteryState)

        assertEquals(MasteryState.IN_PROGRESS, play(failed + List(31) { true }).masteryState)
        assertEquals(MasteryState.MASTERED, play(failed + List(32) { true }).masteryState)
    }

    @Test
    fun `the item already rendered when the check fails does not count as practice`() {
        // The loop renders one ahead, so the answer after a failed thirty was still played at L6.
        // Counted, a miss there took the fade to L4 without one item at L5.
        val failed = (0 until 30).map { attempt(it, correct = it >= 5, fade = 6) }
        val state = SkillStateReducer.replay(skill, failed + attempt(30, correct = false, fade = 6))
        assertEquals(5, state.fade())
    }

    @Test
    fun `practice never drops below the level every earlier node required`() {
        val state = play(answers(right = 0, wrong = 40))
        assertEquals(MetronomeFadeLevel.MASTERY_MINIMUM.level, state.fade())
    }

    @Test
    fun `an answer recorded at the wrong fade is passed over instead of breaking the replay`() {
        // Logs written before the loop recorded the level it played at hold these, and one of them made
        // every later replay throw.
        val stale = attempt(0, correct = true, fade = 0)
        val block = (1..30).map { attempt(it, correct = true, fade = 6) }
        val state = SkillStateReducer.replay(skill, listOf(stale) + block)
        assertEquals(MasteryState.MASTERED, state.masteryState)
    }
}

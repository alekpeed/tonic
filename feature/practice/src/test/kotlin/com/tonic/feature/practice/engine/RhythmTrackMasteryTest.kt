package com.tonic.feature.practice.engine

import com.tonic.core.curriculum.graph.SkillGraph
import com.tonic.core.engine.session.SkillWorkContext
import com.tonic.core.model.ids.SkillId
import com.tonic.core.model.ids.SkillIds
import com.tonic.core.model.items.DifficultyAxis
import com.tonic.core.model.items.Item
import com.tonic.core.model.rhythm.RhythmQuestion
import com.tonic.core.model.state.MasteryState
import com.tonic.core.model.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The rhythm track can be finished: a learner who answers every item correctly masters every `M3` node.
 *
 * The rhythm counterpart of `DebugMasterySeederTest`'s curriculum invariant, and driven through the real
 * [PracticeLoopEngine] rather than a synthetic attempt log on purpose. Three separate defects stopped the
 * track from being finishable while every unit test passed, and each lived in a seam between modules -
 * what the generator draws versus what the evaluator requires, and what the loop records versus what the
 * independence check demands. A hand-built attempt log would have agreed with itself and seen none of them.
 */
class RhythmTrackMasteryTest {
    private class Fixture {
        val attemptRepository = FakeAttemptRepository()
        val skillStateRepository = FakeSkillStateRepository(attemptRepository)
        val engine =
            PracticeLoopEngine(
                attemptRepository,
                skillStateRepository,
                FakeConfusionRepository(),
                FakeSessionRepository(),
                FakeAudioPlayer(),
                FakeAudioInterruptions(),
                Clock { Instant.EPOCH },
            )

        suspend fun states() = skillStateRepository.observeAll().first()

        /** Answers [skill]'s items perfectly until it masters; returns how many it took, or null if it never did. */
        suspend fun masterPerfectly(skill: SkillId): Int? {
            engine.start(
                SkillWorkContext(skill, DifficultyAxis.RHYTHM_AXES.associateWith { 0 }, totalAttempts = 0),
                dueReviews = emptyList(),
                sessionLengthMinutes = LONG_SESSION_MINUTES,
                rootSeed = 4_040L,
                now = Instant.EPOCH,
            )
            for (answered in 1..MAX_ITEMS) {
                val item = engine.state.value.currentItem as? Item.RhythmItem ?: return null
                when (val question = item.question) {
                    is RhythmQuestion.TapItBack -> engine.submitTaps(item.onsetTimesMs, calibrationOffsetMs = 0.0)
                    is RhythmQuestion.WhichPattern -> engine.submitAnswer(question.correctLabel)
                    is RhythmQuestion.WhichBeatIsOne -> engine.submitAnswer(question.correctLabel)
                }
                if (states()[skill]?.masteryState == MasteryState.MASTERED) return answered
            }
            return null
        }
    }

    @Test
    fun `every rhythm node masters for a learner who answers perfectly`() {
        val failures = mutableListOf<String>()
        for (node in SkillGraph.rhythmChain) {
            val fixture = Fixture()
            runCatching { runBlocking { fixture.masterPerfectly(node.id) } }
                .onSuccess { if (it == null) failures += "${node.id.raw}: not mastered in $MAX_ITEMS perfect answers" }
                .onFailure { failures += "${node.id.raw}: $it" }
            fixture.engine.close()
        }
        assertEquals(emptyList(), failures)
    }

    @Test
    fun `mastering a rhythm node opens the next rhythm node and touches nothing in the pitch track`() {
        val fixture = Fixture()
        val states =
            runBlocking {
                fixture.masterPerfectly(SkillIds.M3_BEAT_FIND)
                fixture.states()
            }
        fixture.engine.close()
        assertEquals(setOf(SkillIds.M3_BEAT_FIND, SkillIds.M3_DOWNBEAT), states.keys)
        // From the bottom of every axis: the metronome fade moves one level at a time, so a new node
        // cannot open at the level the previous one finished on.
        assertEquals(
            DifficultyAxis.RHYTHM_AXES.associateWith { 0 },
            states.getValue(SkillIds.M3_DOWNBEAT).axisLevels,
        )
    }

    private companion object {
        /** Far past what a perfect learner needs, so reaching it means the node cannot be mastered. */
        const val MAX_ITEMS = 200

        /** Enough planned slots that the plan never runs out before [MAX_ITEMS] does. */
        const val LONG_SESSION_MINUTES = 60
    }
}

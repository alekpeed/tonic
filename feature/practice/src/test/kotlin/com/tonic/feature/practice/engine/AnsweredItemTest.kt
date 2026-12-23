package com.tonic.feature.practice.engine

import com.tonic.core.engine.session.SkillWorkContext
import com.tonic.core.model.ids.SkillIds
import com.tonic.core.model.items.DifficultyAxis
import com.tonic.core.model.time.Clock
import kotlinx.coroutines.runBlocking
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * An answered item stays on screen while its feedback shows. It has had its one attempt, and nothing
 * that reaches it in that time may record a second or move the session on twice.
 */
class AnsweredItemTest {
    private class Fixture {
        val attemptRepository = FakeAttemptRepository()
        val audioPlayer = FakeAudioPlayer()
        val engine =
            PracticeLoopEngine(
                attemptRepository,
                FakeSkillStateRepository(attemptRepository),
                FakeConfusionRepository(),
                FakeSessionRepository(),
                audioPlayer,
                FakeAudioInterruptions(),
                Clock { Instant.EPOCH },
            )

        val seed: Long?
            get() =
                engine.state.value.currentItem
                    ?.seed

        suspend fun start(holdPlayback: Boolean = false) =
            engine.start(
                SkillWorkContext(
                    SkillIds.M2_DEG_SET_1,
                    DifficultyAxis.RECOGNITION_AXES.associateWith { 0 },
                    totalAttempts = 0,
                ),
                dueReviews = emptyList(),
                sessionLengthMinutes = 5,
                rootSeed = 7L,
                now = Instant.EPOCH,
                holdPlaybackFor = { holdPlayback },
            )

        /** Answers the item on screen and leaves it there for its feedback, as the app does. */
        suspend fun answer() {
            val item = assertNotNull(engine.state.value.recognitionItem)
            engine.submitAnswer(item.targetDegree.canonicalLabel, autoAdvance = false)
        }

        suspend fun recorded(): Int {
            engine.awaitPersistence()
            return attemptRepository.all.size
        }
    }

    @Test
    fun `skipping during feedback records nothing more and loses no item`() {
        val fixture = Fixture()
        runBlocking {
            fixture.start()
            fixture.answer()
            val answered = fixture.seed

            fixture.engine.abandonCurrentItem()
            assertEquals(answered, fixture.seed, "the answer itself moves on; the skip must not do it too")

            fixture.engine.proceedToNextItem()
            assertEquals(1, fixture.recorded())
        }
        fixture.engine.close()
    }

    @Test
    fun `continuing after an interruption during feedback does not drop the next item`() {
        val fixture = Fixture()
        runBlocking {
            fixture.start()
            fixture.answer()
            fixture.engine.pauseForOutputRoute()
            fixture.engine.resumeAfterPause()
            val next = assertNotNull(fixture.seed)

            // The answer's own feedback timer, still running from before the interruption.
            fixture.engine.proceedToNextItem()

            assertEquals(next, fixture.seed, "the learner never got to answer this one")
            assertEquals(1, fixture.recorded(), "the answered item was not also recorded as abandoned")
        }
        fixture.engine.close()
    }

    @Test
    fun `feedback names the item it is about, so a refused answer cannot borrow the last one's`() {
        val fixture = Fixture()
        runBlocking {
            fixture.start()
            fixture.answer()
            assertEquals(fixture.seed, assertNotNull(fixture.engine.state.value.lastFeedback).itemSeed)
        }
        fixture.engine.close()
    }

    @Test
    fun `restarting an item that has already gone leaves the new one alone`() {
        val fixture = Fixture()
        runBlocking {
            fixture.start()
            val first = assertNotNull(fixture.seed)
            assertTrue(fixture.engine.restartPlayback(first, isReplay = true))
            fixture.engine.abandonCurrentItem()
            val played = fixture.audioPlayer.playedBuffers.size

            assertEquals(false, fixture.engine.restartPlayback(first, isReplay = true))
            assertEquals(played, fixture.audioPlayer.playedBuffers.size)
        }
        fixture.engine.close()
    }

    @Test
    fun `a question withheld behind an explanation is not played once it has been discarded`() {
        val fixture = Fixture()
        runBlocking {
            fixture.start(holdPlayback = true)
            fixture.engine.pauseForOutputRoute()
            assertEquals(false, fixture.engine.releaseHeldPlayback())
            assertTrue(fixture.audioPlayer.playedBuffers.isEmpty())
        }
        fixture.engine.close()
    }
}

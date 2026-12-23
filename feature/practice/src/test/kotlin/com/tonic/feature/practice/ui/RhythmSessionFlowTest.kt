package com.tonic.feature.practice.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tonic.core.audio.rhythm.RhythmRenderer
import com.tonic.core.engine.debug.DebugMasterySeeder
import com.tonic.core.model.ids.SkillId
import com.tonic.core.model.ids.SkillIds
import com.tonic.core.model.items.Item
import com.tonic.core.model.rhythm.AudioOutputRoute
import com.tonic.core.model.rhythm.BlockReason
import com.tonic.core.model.rhythm.CalibrationSlot
import com.tonic.core.model.rhythm.RhythmCalibration
import com.tonic.core.model.rhythm.RhythmCalibrations
import com.tonic.core.model.state.AppSettings
import com.tonic.core.model.state.PracticeTrack
import com.tonic.core.ui.components.PlaybackPhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A rhythm session as it is lived: with an explanation in front of it, a help button in the middle of it,
 * headphones that connect half-way, and a pitch session left open from yesterday.
 */
@RunWith(AndroidJUnit4::class)
class RhythmSessionFlowTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val speaker = RhythmCalibration(offsetMs = 30.0, spreadMs = 10.0, tapsUsed = 12)
    private val wired = RhythmCalibration(offsetMs = 55.0, spreadMs = 10.0, tapsUsed = 12)
    private val calibrated = AppSettings(rhythmCalibrations = RhythmCalibrations(speaker = speaker, wired = wired))

    private suspend fun PracticeFixture.await(condition: (PracticeUiState) -> Boolean): PracticeUiState =
        withTimeout(TIMEOUT_MS) { viewModel.uiState.first(condition) }

    private suspend fun PracticeFixture.master(skills: List<SkillId>) =
        skills.forEach { skillStateRepository.update(DebugMasterySeeder.masteredStateFor(it, Instant.EPOCH)) }

    /** Longer than an item takes to play and open for tapping, so what has not happened by then will not. */
    private suspend fun outlast(item: Item.RhythmItem) = delay(RhythmRenderer.durationMs(item).toLong() + 1_000L)

    @Test
    fun `nothing is asked while the explanation is up, however long it is read for`() =
        runBlocking {
            val fixture = PracticeFixture(calibrated, track = PracticeTrack.RHYTHM)
            fixture.viewModel.startIfNeeded()
            val explained = fixture.await { it.item != null }
            assertEquals(IntroKind.RHYTHM_TAP, explained.introKind)

            outlast(explained.item as Item.RhythmItem)

            assertTrue(fixture.audioPlayer.playedBuffers.isEmpty(), "the tapping round played behind the screen")
            assertTrue(fixture.attemptRepository.all.isEmpty(), "and was scored with nobody there to tap")
        }

    @Test
    fun `help stops a rhythm item, and closing it starts the item over`() =
        runBlocking {
            val fixture = PracticeFixture(calibrated, track = PracticeTrack.RHYTHM)
            fixture.audioPlayer.playbackDurationMs = BACKING_MS
            fixture.startPastIntro()
            val item = fixture.await { it.inputEnabled }.item as Item.RhythmItem

            fixture.viewModel.onOpenIntro()
            delay(BACKING_MS + 500L)
            assertTrue(fixture.attemptRepository.all.isEmpty(), "the open tap window was scored behind the help")

            fixture.viewModel.onIntroDismissed()
            val restarted = fixture.await { !it.showIntro && it.phase == PlaybackPhase.LISTENING }
            assertEquals(item.seed, restarted.item?.seed, "the same question, from the top")
        }

    @Test
    fun `replaying while tapping starts over instead of scoring half a performance`() =
        runBlocking {
            val fixture = PracticeFixture(calibrated, track = PracticeTrack.RHYTHM)
            fixture.audioPlayer.playbackDurationMs = BACKING_MS
            fixture.startPastIntro()
            fixture.await { it.inputEnabled }
            fixture.viewModel.onRhythmTap(1_000L)

            fixture.viewModel.onReplay()

            val again = fixture.await { it.phase == PlaybackPhase.LISTENING }
            assertEquals(0, again.tapCount)
            delay(BACKING_MS + 500L)
            assertTrue(fixture.attemptRepository.all.isEmpty(), "the first window was cut short, not finished")
        }

    @Test
    fun `taps are corrected for the output they were made on`() =
        runBlocking {
            val fixture = PracticeFixture(calibrated, track = PracticeTrack.RHYTHM, route = AudioOutputRoute.WIRED)
            fixture.audioPlayer.playbackDurationMs = 200L
            fixture.startPastIntro()

            val attempt =
                withTimeout(TIMEOUT_MS) {
                    fixture.attemptRepository
                        .recentAttempts(SkillIds.M3_BEAT_FIND, limit = 1)
                        .first { it.isNotEmpty() }
                        .first()
                }
            assertEquals(wired.offsetMs, assertNotNull(attempt.rhythm).calibrationOffsetMs)
        }

    @Test
    fun `the block lifts once calibrated, but not before the learner is back on this screen`() =
        runBlocking {
            val fixture = PracticeFixture(AppSettings(), track = PracticeTrack.RHYTHM)
            fixture.viewModel.startIfNeeded()
            fixture.await { it.productionBlock == BlockReason.NOT_CALIBRATED }

            // Off to the calibration screen, which covers this one without destroying it.
            fixture.viewModel.onAppBackgrounded()
            fixture.settingsRepository.setRhythmCalibration(CalibrationSlot.SPEAKER, speaker)
            delay(SETTLE_MS)
            assertNull(fixture.viewModel.uiState.value.item, "a session began under the calibration screen")

            fixture.viewModel.onScreenShown()
            val running = fixture.await { it.item != null }
            assertNull(running.productionBlock)
            assertEquals(false, running.isPaused)
        }

    @Test
    fun `connecting Bluetooth mid-session stops the tapping, and disconnecting gives the session back`() =
        runBlocking {
            val fixture = PracticeFixture(calibrated, track = PracticeTrack.RHYTHM)
            fixture.startPastIntro()

            fixture.routeMonitor.set(AudioOutputRoute.BLUETOOTH)
            fixture.await { it.productionBlock == BlockReason.BLUETOOTH_OUTPUT && it.isPaused }

            fixture.routeMonitor.set(AudioOutputRoute.SPEAKER)
            fixture.await { it.productionBlock == null && it.isPaused }
            fixture.viewModel.onResumeFromPause()
            fixture.await { it.item != null && !it.isPaused }
            assertTrue(fixture.attemptRepository.all.none { !it.isAbandoned }, "nothing was scored on Bluetooth")
        }

    @Test
    fun `a saved session is offered on its own track and goes through the tapping gate`() =
        runBlocking {
            val yesterday = PracticeFixture(calibrated, track = PracticeTrack.RHYTHM)
            yesterday.startPastIntro()
            yesterday.viewModel.onAppBackgrounded()
            yesterday.await { it.isPaused }
            yesterday.engine.awaitPersistence()

            val pitch = PracticeFixture(calibrated, shared = yesterday, track = PracticeTrack.PITCH)
            pitch.viewModel.startIfNeeded()
            assertTrue(
                pitch.await { it.item != null || it.resumableSession != null }.item is Item.FunctionalRecognitionItem,
                "opening pitch must not offer the rhythm session",
            )

            val rhythm =
                PracticeFixture(
                    calibrated,
                    shared = yesterday,
                    track = PracticeTrack.RHYTHM,
                    route = AudioOutputRoute.BLUETOOTH,
                )
            rhythm.viewModel.startIfNeeded()
            rhythm.await { it.resumableSession != null }
            rhythm.viewModel.onResumeSession()
            val blocked = rhythm.await { it.productionBlock != null }
            assertEquals(BlockReason.BLUETOOTH_OUTPUT, blocked.productionBlock)
            assertNull(blocked.item)
        }

    @Test
    fun `reviews stay on their own track, and ask for taps only when taps can be timed`() =
        runBlocking {
            suspend fun plannedReviews(
                track: PracticeTrack,
                route: AudioOutputRoute,
            ): Set<SkillId> {
                val fixture = PracticeFixture(calibrated, track = track, route = route)
                fixture.now = Instant.EPOCH + Duration.ofDays(3_650)
                fixture.master(
                    listOf(
                        SkillIds.M2_DEG_SET_1,
                        SkillIds.M3_BEAT_FIND,
                        SkillIds.M3_DOWNBEAT,
                        SkillIds.M3_BEAT_DIV,
                    ),
                )
                fixture.startPastIntro()
                fixture.viewModel.onAppBackgrounded()
                fixture.await { it.isPaused }
                fixture.engine.awaitPersistence()
                val plan = assertNotNull(fixture.sessionRepository.findResumable(track)?.resumeState).plan
                return plan.plannedSlots
                    .filter { it.isReview }
                    .map { it.skillId }
                    .toSet()
            }

            assertEquals(setOf(SkillIds.M2_DEG_SET_1), plannedReviews(PracticeTrack.PITCH, AudioOutputRoute.SPEAKER))
            // The rhythm node to work on here is M3.BEAT_DIV_RECOG, which is listening and so not blocked.
            assertEquals(
                setOf(SkillIds.M3_BEAT_FIND, SkillIds.M3_DOWNBEAT, SkillIds.M3_BEAT_DIV),
                plannedReviews(PracticeTrack.RHYTHM, AudioOutputRoute.SPEAKER),
            )
            assertEquals(
                setOf(SkillIds.M3_DOWNBEAT),
                plannedReviews(PracticeTrack.RHYTHM, AudioOutputRoute.BLUETOOTH),
            )
        }

    @Test
    fun `skip does nothing once an answer is in`() =
        runBlocking {
            val fixture = PracticeFixture(calibrated, track = PracticeTrack.PITCH)
            fixture.startPastIntro()
            val item = assertNotNull(fixture.await { it.inputEnabled }.recognitionItem)

            fixture.viewModel.onDegreeSelected(item.targetDegree)
            assertTrue(fixture.viewModel.uiState.value.isAnswered)
            fixture.viewModel.onSkip()

            val next = fixture.await { it.item != null && it.item?.seed != item.seed }
            assertNotEquals(item.seed, next.item?.seed)
            fixture.engine.awaitPersistence()
            assertEquals(1, fixture.attemptRepository.all.size)
        }

    private companion object {
        const val TIMEOUT_MS = 20_000L

        /** Long enough to act while the tap window is open. */
        const val BACKING_MS = 2_000L

        /** Long enough for something that should not happen to have happened. */
        const val SETTLE_MS = 500L
    }
}

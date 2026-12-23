package com.tonic.feature.practice.engine

import com.tonic.core.model.ids.SkillId
import com.tonic.core.model.items.AxisChange
import com.tonic.core.model.items.Item
import com.tonic.core.model.rhythm.RhythmScore

/** What a caller (Stage 7's ViewModel, or a headless test harness) needs to render one moment of a session. */
data class PracticeLoopState(
    /**
     * Any item type the practice loop supports — recognition (`M2`, and later `M10`/`M11`) or mode
     * identification (`M9`). The UI branches on the concrete type to choose an answer control; the loop
     * itself no longer needs to know which it is holding (see [PracticeItems]).
     */
    val currentItem: Item? = null,
    /**
     * The skill node [currentItem] belongs to. The item itself deliberately does not carry this — an
     * item is a pure function of its generation inputs — but the UI needs it to decide *which*
     * explanation a moment belongs to: which screen the help affordance recalls, and whether the node
     * the loop just moved onto owes the learner an unseen first-run explanation
     * (docs/11-ONBOARDING-CLARITY.md §3/§5).
     */
    val currentSkillId: SkillId? = null,
    /** True while [currentItem] is one of the 30 forced-L6 `M2.INDEPENDENCE_CHECK` probes, not ordinary practice. */
    val isIndependenceCheckProbe: Boolean = false,
    val itemsCompleted: Int = 0,
    /** The number of ordinary (non-independence-check) slots originally planned for this session. */
    val itemsPlanned: Int = 0,
    val lastFeedback: AnswerFeedback? = null,
    /**
     * The full scoring of the last *tapped* answer, null after any other kind — docs/40-PHASE-4-SPEC.md
     * §7.4.
     *
     * Beside [lastFeedback] rather than inside it, because the two say different things and only one
     * of them is universal: every item type produces a right-or-wrong, and only a production rhythm
     * item produces a list of where each tap landed. §7.4 calls that visual "the most instructive
     * feedback in the whole module" and forbids reducing it to a percentage, so it is carried whole
     * rather than summarized on the way out.
     */
    val lastRhythmScore: RhythmScore? = null,
    val isFinished: Boolean = false,
    /** The persisted `SessionRepository` row id for the current run, set once [PracticeLoopEngine.start] creates it - `summary/{sessionId}`'s own nav argument. */
    val sessionId: Long? = null,
    /**
     * True after an interruption (docs/06-AUDIO-ENGINE.md §8) discarded the current item and stopped
     * playback. The session is *not* over — resume state has been persisted and
     * [PracticeLoopEngine.resumeAfterPause] continues from the next item. Distinct from [isFinished],
     * which means the plan ran out.
     */
    val isPaused: Boolean = false,
    /**
     * Set for exactly the item on which a difficulty axis changed, null otherwise — the signal the
     * practice screen turns into docs/11-ONBOARDING-CLARITY.md §9.3's one-line announcement. Clears on
     * the next item by construction, since that item's levels match the one before it.
     */
    val axisChange: AxisChange? = null,
    /** When this run began and when its wall-clock budget ends — what the practice screen's time bar is drawn from. */
    val sessionStartedAt: java.time.Instant? = null,
    val sessionEndsAt: java.time.Instant? = null,
)

/** Shown briefly after [PracticeLoopEngine.submitAnswer], before the next item starts. */
data class AnswerFeedback(
    val correct: Boolean,
    val correctLabel: String,
    /**
     * Which item this is about. An answer that arrives just after an interruption is not accepted, and
     * without this the caller would read the *previous* item's feedback as a reply to it.
     */
    val itemSeed: Long,
)

/**
 * Why the loop was interrupted — docs/06-AUDIO-ENGINE.md §8. Every one of these discards the current
 * item rather than scoring it ("do not score an item the user could not hear"); they differ only in
 * whether playback is expected to come back on its own.
 */
enum class InterruptionReason {
    /** The user chose to leave the practice screen - docs/08-UI-SPEC.md §2a. Same discard-and-persist path as a platform interruption; nothing about leaving may lose progress. */
    USER_EXIT,

    /** `AUDIOFOCUS_LOSS_TRANSIENT` (call, notification) or a duck request, which the spec says to treat as a pause, never a duck. Restores on regain. */
    TRANSIENT_FOCUS_LOSS,

    /** `AUDIOFOCUS_LOSS`: "end the session cleanly, persist resume state." No automatic restore. */
    PERMANENT_FOCUS_LOSS,

    /** `ACTION_AUDIO_BECOMING_NOISY` — headphones unplugged. No automatic restore; the user chooses when to continue. */
    BECOMING_NOISY,

    /** The app was backgrounded (a real `ON_STOP`, not a configuration change). */
    BACKGROUNDED,

    /** Sound moved to an output that tapping cannot be timed on, such as Bluetooth - docs/40-PHASE-4-SPEC.md §4.2. */
    OUTPUT_ROUTE,
}

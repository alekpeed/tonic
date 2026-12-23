# 21 — Handoff

**Written 2026-12-23, at `7a3bccd`, for a session moving from the cloud to the maintainer's own
machine.** A dated snapshot, not authority. Check every claim here against the repository before relying
on it — this file has been wrong before, always because something was asserted rather than measured.

It replaces the 2026-08-24 handoff and carries over what is still true in it. It also holds the full
code audit (§6) and the improvement ideas (§7), which until now existed only in a chat.

**Start here:** read `CLAUDE.md`, then §1, §3 and §5 of this file.

---

## 1. Where the build stands

| Phase | Scope | State |
|---|---|---|
| 1 | `M0` diagnostic, `M2` major diatonic | Built |
| 2 | `M9` mode ID, `M10` minor, `M11` chromatic, `M12` audiation, data export | Built |
| 3 | Optional sung response | Built. Device measurements mostly still owed (`30-PHASE-3-SPEC.md` §9) |
| 4 | Rhythm (`M3`) | Built through the independence check, and since this session every node can be finished. Hardening is open — §5, §6 |

**Branch:** all work is on `claude/handoff-stage-3-verification-hi56ne`, pushed. `main` is more than fifty
commits behind it, and a plain clone gives you `main`. So:

    git clone https://github.com/alekpeed/tonic.git && cd tonic
    git checkout claude/handoff-stage-3-verification-hi56ne

No pull request has been opened for this branch; the maintainer has not asked for one.

**CI:** the last run known green when this was written is #90, at `eeefbb8`, which covers the rhythm-node
fixes. The practice-session fixes after it (§4) had compiled but not been through a finished run. **Look at
the newest run on the branch before building on them.**

**Not built, on purpose:** `M1` is folded into `M0`'s remediation path. `M4`–`M6`, `M8.MODAL` and
`M8.EXTENDED_HARMONY` are reserved ids only. `M8.MINOR_MODE` and `M8.CHROMATIC_DEGREES` shipped early as
`M10` and `M11` and must never be repointed. `M7` does not exist. There is no Phase 5 spec.

---

## 2. What CI green means, and what it doesn't

**CI is the compiler.** By the rule in §3 nothing is compiled locally, so a push is the first time any
code meets a compiler.

**Green means the logic and the simulated flows, not real hardware.** A green suite proves the code is
internally consistent given its test doubles; it says nothing about whether those doubles model
hardware correctly. Two concrete, still-live instances:

- Every sung-response test drives `FakeMicrophoneSource`, which returns synthesized audio at exactly
  known frequencies — the right way to test the pitch analyzer, no way at all to test real capture.
- `OutputTimebaseTest` (rhythm) proves the frame→instant arithmetic is right *given a correct reading*;
  it says nothing about whether the platform's own reported readings are correct — that needs a device
  (`40-PHASE-4-SPEC.md` §10 q2).

Conflating "the logic is right" with "the measurement is right" is how a green suite comes to stand for
something it never checked. Keep the two claims separate in review, not just in code.

---

## 3. Working locally — read before the first command

**The no-local-builds rule still stands until the maintainer changes it.** `CLAUDE.md` §8 says no
`scripts/verify.sh`, no `scripts/android-sdk.sh` and no `./gradlew`: push, and let CI decide. Its stated
reason is what a build costs in the cloud sandbox. On the maintainer's own machine, perhaps with Android
Studio, that reason may not hold — but it is a rule, so ask, and change `CLAUDE.md` if the answer is yes.
It is worth asking early: one of this session's CI rounds (#91) went on an error a compiler reports in seconds.

What is allowed locally either way:

- `scripts/ktlint.sh` before every push. Needs Java and, once, about 70 MB of download.
- `python3 scripts/symcheck.py $(git diff --name-only HEAD -- '*.kt')`, which catches unresolved top-level
  symbols. With no files it prints CLEAN and checks nothing, and it always exits 0, so read the output.

If local builds are allowed: a JDK, 17 or later (CI uses 21; 17 is only the bytecode target), Android SDK
platform 35 and build-tools 35.0.0, then `scripts/verify.sh`. CI runs that same script, then checks that the
Room schemas are committed and that the APK is signed with the committed key. Android Studio supplies the SDK
and writes `local.properties`; it has to be recent enough for AGP 9.3.1. `scripts/android-sdk.sh` is for Linux
machines without it.

**CI** is `.github/workflows/verify.yml`, on every push to any branch, about ten minutes. A new push
cancels the run in progress on the same branch. The `app-debug-apk` artifact is the installable build and
installs over the previous one, keeping its data; `verify-log` is the full log. Both are deleted after 14
days; run the workflow by hand from the Actions tab to get a fresh APK.

**Process**, all of it in `CLAUDE.md` §2 and §8: build it, test it, move on; small single-purpose commits;
short replies; questions through the prompt; never report green without naming the CI run.

---

## 4. What changed since `140ebbf`

**Rhythm could not be finished.** Four separate defects, none visible to the suite because no test drove a
rhythm node to mastery. `RhythmTrackMasteryTest` now plays every one through the real practice loop. It
failed on the old code (run #89) and passes with the fixes (run #90, `eeefbb8`).

- `M3.SYNCOPATION_RECOG` waited for a figure no item ever asked about, and drowned out the ones it did.
- `M3.INDEPENDENCE_CHECK` threw on its first answer. It is now pass or fail over a block of thirty; failing
  drops the metronome fade to L5 for practice, and two right answers in a row reopen the check.
- `M3.DOWNBEAT` could be impossible to answer by ear. "One" is now always the sound with the longest space
  after it, over at least two bars, and any "one" the learner heard counts (`40-PHASE-4-SPEC.md` §3.4).
- Mastering a rhythm or mode-identification node opened `M2.DEG_SET_1` instead of its own successor.

`M3.METER_CHANGE` was masterable without hearing a meter change; it now always contains one.

**Practice sessions.** All twelve session bugs from the audit, plus what reviewing the fixes turned up:

- Rhythm nodes have their own explanations (tapping, choosing, finding "one") instead of the major-scale one.
- A rhythm item waits behind an explanation. Its tap window used to open and close unseen and score a miss.
- Closing help, or replaying while tapping, starts the item over.
- Taps are corrected for the output in use, not always the speaker.
- The tapping gate covers resumed sessions and route changes, and lifts on its own once calibrated or off
  Bluetooth. `PracticeViewModel.watchProductionGate` is the one place that follows it.
- Each track resumes its own session, and reviews stay on the session's track.
- An answered item gets exactly one attempt. Skip is off while feedback shows.
- Pausing stops the item's clock, and leaving the app during a call no longer resumes in the background.

**Two existing tests were changed, because each asserted a defect:** `ModuleIntroKindTest` expected rhythm
to show the major-scale screen, and `RhythmTrackTest` passed only because tapping ran behind the
explanation. One test comment was corrected as well (`M3RecognitionItemTest`, four figures to three).

---

## 5. What to do next

**First, on a phone.** Nothing on the JVM can answer these, and only the ticked line has been tried:

- [x] Calibration run, metronome, tap surface — all reported good
- [ ] **`M3.DOWNBEAT`: can you hear which note is "one"?** Settings → Developer options → `M3.DOWNBEAT`. The
      sound of this node changed this session and nobody has heard it. **The jump erases all progress on both
      tracks, every time, and nothing can restore it.** If the progress on that phone matters, play up to the
      node instead, or use another device.
- [ ] Does tap scoring agree with your own sense of timing, at more than one tempo?
- [ ] `M3.COMPOUND`, `M3.METER_CHANGE` and `M3.INDEPENDENCE_CHECK` — no device time at all
- [ ] Is calibration stable across several runs?
- [ ] Connect Bluetooth in the middle of a rhythm session: it should stop, say why, and give the session back
- [ ] Do the three new rhythm explanations make sense?
- [ ] Oboe against `AudioTrack` (`40-PHASE-4-SPEC.md` §10 q1), and whether Android's reported latency can be
      trusted (§10 q2)
- [ ] Phase 2: can the exercises actually be done? Holding a note in mind across `M12`'s silent gap, whether
      the ladder gives the mode away in `M10.MIXED_MODE`, twelve ladder positions on a real screen
      (`09-BUILD-PLAN.md`)
- [ ] Phase 3: singing into a real microphone (`30-PHASE-3-SPEC.md` §9, q1 and q5)

**Then, in code, in this order:**

1. Answer time is saved as 0 for every attempt. Small, and every answer until it is fixed is lost data.
2. The Progress crash on `"b3"`-style labels (§6.1).
3. The start cue missing at metronome fade L7 (§6.1).
4. The rest of §6, or an idea from §7 — the maintainer's choice.

---

## 6. Audit: what is still open

From a full read of the code. Everything fixed since is left out. *Plausible* means reasoned from the code
and never seen happen; nothing here has been reproduced on a device.

### 6.1 Bugs

- [ ] **Answer time is always 0.** No caller passes `latencyMs` to `PracticeLoopEngine.submitAnswer` or
      `submitTaps`, though `02-PEDAGOGY.md` §6 says it is recorded.
- [ ] **Progress can crash** once the current node is past major: `ProgressViewModel.kt:82` calls `toInt()` on
      every mix-up label, and those are `"b3"` in `M10`/`M11`, `"MAJOR"`/`"MINOR"` in `M9`, and
      `"MATCHED"`/`"TOO_LOW"`/`"TOO_HIGH"` in `M12`. It crashes when a mix-up passes 10% of its target's
      answers. Parsing accidentals alone does not fix it; `M9` and `M12` have no degrees to show.
- [ ] Progress judges `M9` and `M12` nodes with the recognition evaluator, so "what's blocking" is wrong.
- [ ] **At metronome fade L7 a tapping item gives no cue for when to start.** `announcesTempoAtBlockStart` is
      set and nothing reads it. Learners reach L7 routinely, miss there, and drop back.
- [ ] A node stamped by the debug jump is un-mastered by the first answer recorded on it, because the replay
      sees only that answer. Reviews and "practice listening instead" both do this.
- [ ] Debug jump leaves old sessions behind and is not atomic, so a resume into wiped progress is possible.
- [ ] Data export omits every sung and rhythm field.
- [ ] `PREDICT_GAP` steps by 2; `CLAUDE.md` §2 names it as an axis that must step by 1 (`DifficultyAxis.kt:80`).
- [ ] Rhythm and `M12` warm-up items are no easier: only `CADENCE_FADE` is reduced, never `METRONOME_FADE` or
      `PREDICT_GAP`. The reduction is written twice: `PracticeLoopEngine.reducedCadenceFade` and
      `SessionComposer.reducedAxisLevels`.
- [ ] With singing on, `M12`'s first item runs behind its explanation, so the microphone can open while the
      learner is still reading. *Plausible.*
- [ ] "Never end on a failure" (`07-ADAPTIVE-ENGINE.md` §8) never happens:
      `SessionComposer.appendFailureRecoveryIfNeeded` has tests and no production caller.
- [ ] The minor independence check runs, but its result is shown nowhere: `ProgressViewModel.loadIndependenceCheck`
      reads only `M2.FULL_DIATONIC`.

### 6.2 Settings that do nothing

- [ ] Theme: never read by `MainActivity`
- [ ] Daily reminder: stored only; no scheduling or notification code exists
- [ ] Audible taps: passed down to `TapSurface`, whose `onAudibleTap` nothing supplies
- [ ] Sound effects, and "octave agnostic" singing: read only by the Settings screen
- [ ] Calibration spread: measured and stored, never used to widen the tolerance window

### 6.3 Missing or confusing for the learner

- [ ] Rhythm does not appear on Home's or Progress's picture of where you are
- [ ] `M9` nodes show blank titles on Progress, and Home reads "You're working on:" with nothing after it while
      one is current. `M10`–`M12` rows look like `M2` rows. Nodes need display names
- [ ] No visual pulse or count-in cue (`40-PHASE-4-SPEC.md` §7.3)
- [ ] Rhythm explanations are words only; none plays an example first (`40-PHASE-4-SPEC.md` §7.1, §7.6)
- [ ] No taps at all is scored wrong rather than "unclear"
- [ ] Passing or failing the rhythm independence check, and progress through its thirty, is shown nowhere.
      `RhythmIndependenceCheck.Result.toVerdict` exists for it and has no caller
- [ ] "Which one did you hear?" choices are bare 1, 2, 3, and nothing marks which one is sounding
- [ ] "Calibration" means the diagnostic on screen but the tap-latency measurement in code and docs. Learners see
      "Tap timing" for the latter; only Settings' discard text ("Your calibration and skill progress are kept")
      is ambiguous
- [ ] Accessibility: the tap surface has no click action for TalkBack; some strings are hardcoded
- [ ] No route through rhythm for someone who cannot tap (`40-PHASE-4-SPEC.md` §7.6)

### 6.4 Robustness

- [ ] An unknown enum value in the database crashes the read
- [ ] A corrupt settings file throws in every collector
- [ ] Every answer replays that skill's whole history, so the cost grows with use
- [ ] Audio focus requests are replaced without being abandoned
- [ ] An exception on the audio thread crashes the app. *Plausible.*
- [ ] The calibration metronome may keep playing after leaving its screen. *Plausible.*
- [ ] Home can flash before onboarding. *Plausible.*

### 6.5 Tests, build, docs

- [ ] `SungPredictionTest` has flaked in CI: it races two real-time delays. The durable fix is injecting the
      dispatcher into `PracticeLoopEngine`, which hardcodes `Dispatchers.Default` — but read §8 on
      virtual time first
- [ ] CI's actions are on deprecated Node 20 versions
- [ ] `versionName` is fixed at 0.1, so builds cannot be told apart on the phone
- [ ] `!!` in `MasteryEvaluator.kt:156` and `:211`, against `CLAUDE.md` §6
- [ ] About 55 comments cite `09-BUILD-PLAN.md`, many quoting acceptance criteria that file no longer holds.
      (Bare stage numbers still resolve: `Stage N` means `1.N`.) Several say something is not built that is:
      `ProductionReadiness.kt:33`, `PracticeViewModel.kt:65`, the `ModuleMarker.kt` files
- [ ] Six retired intro-seen settings and a few debug paths are dead code

### 6.6 Unmeasured numbers

Three sets of numbers are reasoned, not measured, and all need taps from a real device:

- The four `TIMING_TOLERANCE` windows, 0.25 to 0.0833 of a beat (`ToleranceWindows.kt`, `40-PHASE-4-SPEC.md` §6.2)
- The drift limit of 0.02 (`40-PHASE-4-SPEC.md` §5.3)
- The calibration plausibility limits: -120 ms, 250 ms and 0.4 of a beat (`Calibrator.kt`)

`SungToleranceMeasurementTest` shows how to report a measurement as a test, but it runs on synthetic input and
cannot settle these.

---

## 7. Ideas for new work

Thirty-nine ideas were checked against the code, `CLAUDE.md` §7 and the pedagogy; these survived, best
first within each size. Whether each helps is judgment, not research. **None is approved.**

**Small**
1. **Hear the note go home.** After a miss, the right note steps home (4-3-2-1) as the ladder lights. Off at
   the cadence levels that withhold home, where it would hand it back.
2. **Compare a mix-up.** Tap "you often hear 4 as 3" on Progress and flip between the two. Needs the crash
   in §6.1 fixed first.
3. **Keep the screen on, and warn when the volume is off.** A phone that locks mid-question loses it.
4. **"That sounded wrong" button.** Marks the question on screen, with its seed and settings, to replay and
   debug later.
5. **Ease back in after a couple of weeks away.** That one session starts gentler; saved progress is untouched.

**Medium**
6. **Let mistakes steer practice.** Specified in `07-ADAPTIVE-ENGINE.md` §4 and half built:
   `ConfusionTracker.remediationWeights` has no production caller.
7. **Free-play ladder.** Tap any note you have met and hear it against home, unscored.
8. **Restore from an export.** Export exists, import does not, and `allowBackup` is off, so losing the phone
   loses everything. *Needs approval:* the Phase 2 spec deferred import.
9. **Then-and-now progress.** "In March you needed four chords to find 5. Now you need none."
10. **Hear your taps** played back over the rhythm.

**Large**
11. **Find home yourself.** A short original tune with no chords first; pick the note that feels like home.
    Every exercise today supplies home, and real music does not. *Needs approval and a module number.* The
    closest of these to what the app is for.
12. **Work out a real song by ear**, played on another device. *Needs approval:* naming a commercial song may break
    `CLAUDE.md` §7, and the earlier real-music module, `M7`, was dropped for good (`02-PEDAGOGY.md` §9). Read that
    first.

---

## 8. Structural lessons still worth carrying forward

**A feature is not done until production code calls it — and "production code" includes debug
tooling.** The `18f12de` bug (the Settings debug "jump to node" list was built from the pitch chain alone, so no
`M3` node had a button) is an instance of the same shape that cost three stages in Phase 3
(`sungResponseEnabled` landing with no way to switch it on, each stage a correct screen and a correct
resolver joined by one wrong line in the composition layer, in a place nothing tested): something
existed, was correctly implemented, and simply was never wired to be *reached*. The debug jump list is
not user-facing, so it sat outside the reachability discipline `CLAUDE.md` §2 names — worth treating
debug affordances as subject to the same rule, not exempt from it because a real learner never sees
them. Generalized: state the route, then check the route.

**A scripted edit is not verified by writing it.** A find-and-replace once matched nothing because an
earlier replacement in the same script had already changed the anchor text, and it was pushed
unverified. When editing with a script, assert the intended text is actually present afterward — not
just that the script exited zero.

**Measurements get written and then made invisible.** Three separate times now, a real measurement test
went green with its printed numbers swallowed because a module's `build.gradle.kts` lacked
`testLogging { showStandardStreams = true }`. `:core:audio`, `:core:curriculum` and `:core:engine` all
carry it now. Any new measurement test in a module that doesn't yet: check first.

**Reading a CI failure** — the `verify-log` artifact carries the full build log; `scripts/verify.sh`
extracts compiler diagnostics and failing test names before falling back to a raw tail, because a tail
on a compile failure ends with "See log for more details" and none of the details.

**Local checks that exist and what they can't see:** `scripts/ktlint.sh` (run before every push, per
`CLAUDE.md` §8 — the sole local-run exception) and `scripts/symcheck.py` are fast and worth it, but
neither sees a kover coverage floor, Android Lint, a test whose premise your change invalidated, a
coroutine deadlock, or **member access on an existing object** — `symcheck` only resolves top-level
symbols, so a nonexistent member of a real object passes it clean. A change naming members of an
existing type needs those checked by hand.

**The `ktlint.sh` pin is load-bearing in both directions.** It must be re-derived from the ktlint
Gradle plugin's own resolved jar after any `ktlintGradle` version bump — a pin sampled from CI runs
once agreed with the build everywhere it happened to be sampled and silently disagreed elsewhere,
passing a file locally that `ktlintCheck` then failed in CI.

**Virtual-time test conversion is a known hazard, not yet safely done anywhere in this codebase.** An
attempt on 2026-08-22 hung CI for 37 minutes: replacing a `withTimeout` real-time bound with an
unbounded `while (found == null) { delay(POLL_MS) }` is fine under a real dispatcher and an infinite
loop under `runTest`'s virtual time, because every iteration schedules more work and the scheduler
never idles. `PracticeLoopEngine` still holds a hardcoded
`CoroutineScope(SupervisorJob() + Dispatchers.Default)` that no test scheduler can advance. The rule for
the next attempt: every virtual-time loop needs a virtual-time bound (an iteration cap or a deadline
against `currentTime`), and every wait on engine work needs a real-time bound on a real dispatcher —
two separate mechanisms. Convert one test class at a time.

**Review what cannot be compiled.** Both batches of fixes in this session were read by independent
reviewers. The first found that a correct fix had pushed half its answer buttons off the screen; the
second found that an item's clock could run over the next item and crash. Neither would have failed a
test. A Kotlin rule worth remembering when reading: a value class such as `SkillId` cannot be a `vararg`.

**A test can pass because of the bug.** `RhythmTrackTest` tapped into a window that was open behind an
explanation screen. When a fix breaks a test, ask which of the two is wrong, and say so when it is the test.

package com.tonic.feature.practice.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import com.tonic.core.ui.components.StageHeader
import com.tonic.core.ui.theme.TonicSpacing
import com.tonic.core.ui.theme.TonicTheme
import com.tonic.feature.practice.R

/**
 * What a rhythm exercise asks — docs/40-PHASE-4-SPEC.md §7.1.
 *
 * Rhythm had no explanation of its own, so its nodes fell through to the major-scale one and a learner
 * about to tap a beat was told about home notes and a ladder. One screen per task shape rather than one
 * for the module, because the three have nothing to explain in common: which time through is your turn,
 * which of the rhythms that follow is number one, and what "one" even is.
 *
 * Words only. The exercise itself is a rhythm played once before anything is asked, so the first item
 * is already the worked example.
 */
@Composable
internal fun RhythmIntroContent(
    kind: IntroKind,
    onStart: () -> Unit,
) {
    val (title, paragraphs) = copyFor(kind)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(TonicSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StageHeader(stringResource(R.string.practice_stage_name))

        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("rhythm_intro_${kind.name}"),
        )
        Spacer(modifier = Modifier.height(TonicSpacing.lg))

        paragraphs.forEach { IntroParagraph(stringResource(it)) }

        Spacer(modifier = Modifier.height(TonicSpacing.lg))
        Button(onClick = onStart, modifier = Modifier.testTag("rhythm_intro_start")) {
            Text(stringResource(R.string.rhythm_intro_start))
        }
    }
}

private fun copyFor(kind: IntroKind): Pair<Int, List<Int>> =
    when (kind) {
        IntroKind.RHYTHM_CHOICE ->
            R.string.rhythm_choice_intro_title to
                listOf(
                    R.string.rhythm_choice_intro_what_you_hear,
                    R.string.rhythm_choice_intro_numbers,
                )

        IntroKind.RHYTHM_DOWNBEAT ->
            R.string.rhythm_downbeat_intro_title to
                listOf(
                    R.string.rhythm_downbeat_intro_groups,
                    R.string.rhythm_downbeat_intro_what_you_hear,
                    R.string.rhythm_downbeat_intro_listen_for,
                    R.string.rhythm_downbeat_intro_counting,
                )

        else ->
            R.string.rhythm_tap_intro_title to
                listOf(
                    R.string.rhythm_tap_intro_listen,
                    R.string.rhythm_tap_intro_your_turn,
                    R.string.rhythm_tap_intro_clicks_fade,
                )
    }

@Preview(name = "Tap it back")
@Composable
private fun RhythmTapIntroPreview() {
    TonicTheme(dynamicColor = true) {
        RhythmIntroContent(kind = IntroKind.RHYTHM_TAP, onStart = {})
    }
}

@Preview(name = "Find one")
@Composable
private fun RhythmDownbeatIntroPreview() {
    TonicTheme(dynamicColor = true) {
        RhythmIntroContent(kind = IntroKind.RHYTHM_DOWNBEAT, onStart = {})
    }
}

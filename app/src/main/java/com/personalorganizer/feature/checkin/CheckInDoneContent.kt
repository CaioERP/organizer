package com.personalorganizer.feature.checkin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.contentColorOn
import com.personalorganizer.ui.theme.organizerColors

/** Tela final do check-in: resumo do que foi respondido e a sequência. */
@Composable
fun CheckInDoneContent(
    summary: CheckInDoneSummary,
    onAddNote: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = Space.screen, vertical = Space.l),
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(colors.highlight),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = OrganizerIcons.Check,
                    contentDescription = null,
                    tint = contentColorOn(colors.highlight),
                    modifier = Modifier.size(36.dp),
                )
            }
            Spacer(modifier = Modifier.height(Space.xl))
            Text(
                text = stringResource(R.string.checkin_done_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(Space.s))
            Text(
                text = stringResource(R.string.checkin_done_answered, summary.answered, summary.total),
                style = MaterialTheme.typography.bodyLarge.merge(OrganizerTextStyles.numeric),
                color = colors.soft,
                textAlign = TextAlign.Center,
            )
            if (summary.streakDays > 0) {
                Spacer(modifier = Modifier.height(Space.l))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    Icon(
                        imageVector = OrganizerIcons.Flame,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = pluralStringResource(
                            R.plurals.streak_days_in_a_row,
                            summary.streakDays,
                            summary.streakDays,
                        ),
                        style = MaterialTheme.typography.titleMedium.merge(OrganizerTextStyles.numeric),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onAddNote,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(
                text = stringResource(R.string.checkin_done_add_note),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(modifier = Modifier.height(Space.s))
        Button(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.action,
                contentColor = colors.onAction,
            ),
        ) {
            Text(
                text = stringResource(R.string.checkin_done_close),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

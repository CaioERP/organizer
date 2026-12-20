package com.personalorganizer.feature.checkin.questions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personalorganizer.R
import com.personalorganizer.domain.model.AnswerValue
import com.personalorganizer.ui.theme.contentColorOn

@Composable
fun YesNoQuestion(
    emoji: String,
    accentColor: Color,
    currentValue: AnswerValue.YesNo?,
    onAnswer: (AnswerValue.YesNo) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val yesSelected = currentValue?.yes == true
        val noSelected = currentValue?.yes == false

        Surface(
            modifier = Modifier
                .weight(1f)
                .height(124.dp)
                .clickable { onAnswer(AnswerValue.YesNo(true)) },
            shape = RoundedCornerShape(22.dp),
            color = if (yesSelected) accentColor else Color.Transparent,
            border = BorderStroke(
                width = 1.5.dp,
                color = if (yesSelected) accentColor else MaterialTheme.colorScheme.outline,
            ),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = emoji, fontSize = 28.sp)
                Text(
                    text = stringResource(R.string.checkin_yes),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (yesSelected) contentColorOn(accentColor) else MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        Surface(
            modifier = Modifier
                .weight(1f)
                .height(124.dp)
                .clickable { onAnswer(AnswerValue.YesNo(false)) },
            shape = RoundedCornerShape(22.dp),
            color = if (noSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
            border = BorderStroke(
                width = 1.5.dp,
                color = if (noSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            ),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.checkin_no),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (noSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

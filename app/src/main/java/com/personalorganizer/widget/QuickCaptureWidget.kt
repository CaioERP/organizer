package com.personalorganizer.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.personalorganizer.App
import com.personalorganizer.R
import com.personalorganizer.ui.nav.AppDeepLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.personalorganizer.ui.theme.Space

class QuickCaptureWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(120.dp, 64.dp),
            DpSize(180.dp, 84.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as App).container
        val settings = withContext(Dispatchers.IO) {
            container.settings.settings.first()
        }
        provideContent {
            WidgetTheme(mode = settings.theme) {
                QuickCaptureWidgetContent(onboardingDone = settings.onboardingDone)
            }
        }
    }
}

@Composable
fun QuickCaptureWidgetContent(
    onboardingDone: Boolean,
    context: Context = LocalContext.current,
) {
    if (!onboardingDone) {
        NeedsOnboardingWidgetContent(context)
        return
    }
    val colors = WidgetColors.current
    Column(
        modifier = widgetContainerModifier(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = context.getString(R.string.widget_capture_title),
            style = TextStyle(color = colors.soft, fontSize = 12.sp),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(8.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(colors.noteBg)
                    .cornerRadius(11.dp)
                    .padding(vertical = Space.s)
                    .clickable(actionStartActivity(AppDeepLink.toIntent(context, AppDeepLink.NewNote))),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = context.getString(R.string.widget_capture_note),
                    style = TextStyle(
                        color = colors.noteInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(colors.waterBg)
                    .cornerRadius(11.dp)
                    .padding(vertical = Space.s)
                    .clickable(actionStartActivity(AppDeepLink.toIntent(context, AppDeepLink.NewLink))),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = context.getString(R.string.widget_capture_link),
                    style = TextStyle(
                        color = colors.water,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

package com.personalorganizer.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.personalorganizer.R
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.theme.Palette

object WidgetPrefs {
    val CATEGORY_ID = longPreferencesKey("category_id")
}

object WidgetColors {
    val paper = ColorProvider(Palette.paper)
    val ink = ColorProvider(Palette.ink)
    val soft = ColorProvider(Palette.soft)
    val wash = ColorProvider(Palette.wash)
    val water = ColorProvider(Palette.water)
    val waterBg = ColorProvider(Palette.waterBg)
    val move = ColorProvider(Palette.move)
    val moveBg = ColorProvider(Palette.moveBg)
    val flame = ColorProvider(Palette.flame)
    val noteBg = ColorProvider(Palette.selectedBg)
    val noteInk = ColorProvider(Color(0xFFA46A00))
    val white = ColorProvider(Color.White)
}

fun widgetContainerModifier(): GlanceModifier =
    GlanceModifier
        .fillMaxSize()
        .background(WidgetColors.paper)
        .cornerRadius(24.dp)
        .padding(12.dp)

fun reconfigureIntent(context: Context, appWidgetId: Int): Intent =
    Intent(context, WidgetConfigActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
    }

@Composable
fun NeedsOnboardingWidgetContent(context: Context = LocalContext.current) {
    Column(
        modifier = widgetContainerModifier().clickable(
            actionStartActivity(AppDeepLink.toIntent(context, AppDeepLink.Today)),
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = context.getString(R.string.widget_needs_onboarding),
            style = TextStyle(
                color = WidgetColors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

@Composable
fun ArchivedWidgetContent(
    appWidgetId: Int,
    context: Context = LocalContext.current,
) {
    Column(
        modifier = widgetContainerModifier().clickable(
            actionStartActivity(reconfigureIntent(context, appWidgetId)),
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = context.getString(R.string.widget_category_archived),
            style = TextStyle(
                color = WidgetColors.soft,
                fontSize = 12.sp,
            ),
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        Text(
            text = context.getString(R.string.widget_reconfigure),
            style = TextStyle(
                color = WidgetColors.water,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

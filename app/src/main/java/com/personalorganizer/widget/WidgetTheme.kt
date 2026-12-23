package com.personalorganizer.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.DimenRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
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
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.theme.DarkOrganizerColors
import com.personalorganizer.ui.theme.LightOrganizerColors

object WidgetPrefs {
    val CATEGORY_ID = longPreferencesKey("category_id")
}

@Immutable
data class WidgetColorPalette(
    val surface: ColorProvider,
    val ink: ColorProvider,
    val onAction: ColorProvider,
    val soft: ColorProvider,
    val wash: ColorProvider,
    val action: ColorProvider,
    val positive: ColorProvider,
    val alert: ColorProvider,
    val white: ColorProvider,
)

private fun widgetColorProvider(mode: ThemeMode, day: Color, night: Color): ColorProvider =
    when (mode) {
        ThemeMode.SYSTEM -> DayNightColorProvider(day = day, night = night)
        ThemeMode.LIGHT -> ColorProvider(day)
        ThemeMode.DARK -> ColorProvider(night)
    }

fun widgetColorsFor(mode: ThemeMode): WidgetColorPalette = WidgetColorPalette(
    surface = widgetColorProvider(mode, LightOrganizerColors.surface, DarkOrganizerColors.surface),
    ink = widgetColorProvider(mode, LightOrganizerColors.ink, DarkOrganizerColors.ink),
    onAction = widgetColorProvider(mode, LightOrganizerColors.onAction, DarkOrganizerColors.onAction),
    soft = widgetColorProvider(mode, LightOrganizerColors.soft, DarkOrganizerColors.soft),
    wash = widgetColorProvider(mode, LightOrganizerColors.surfaceHigh, DarkOrganizerColors.surfaceHigh),
    action = widgetColorProvider(mode, LightOrganizerColors.action, DarkOrganizerColors.action),
    positive = widgetColorProvider(mode, LightOrganizerColors.positive, DarkOrganizerColors.positive),
    alert = widgetColorProvider(mode, LightOrganizerColors.alert, DarkOrganizerColors.alert),
    white = ColorProvider(Color.White),
)

val LocalWidgetColors = staticCompositionLocalOf { widgetColorsFor(ThemeMode.SYSTEM) }

object WidgetColors {
    val current: WidgetColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalWidgetColors.current
}

@Composable
fun WidgetTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalWidgetColors provides widgetColorsFor(mode), content = content)
}

/** Raio do fundo do widget: o do sistema (API 31+) ou o fallback fixo. */
sealed interface WidgetRadius {
    data class SystemResource(@DimenRes val resId: Int) : WidgetRadius
    data class Fixed(val size: Dp) : WidgetRadius
}

private val FALLBACK_WIDGET_RADIUS = 16.dp

/** Antes do Android 12 o launcher não define o raio e o recurso do sistema não existe. */
fun widgetCornerRadius(sdkInt: Int): WidgetRadius =
    if (sdkInt >= Build.VERSION_CODES.S) {
        WidgetRadius.SystemResource(android.R.dimen.system_app_widget_background_radius)
    } else {
        WidgetRadius.Fixed(FALLBACK_WIDGET_RADIUS)
    }

private fun GlanceModifier.cornerRadius(radius: WidgetRadius): GlanceModifier =
    when (radius) {
        is WidgetRadius.SystemResource -> cornerRadius(radius.resId)
        is WidgetRadius.Fixed -> cornerRadius(radius.size)
    }

/** Raio dos botões internos, uma etapa menor que o do fundo. */
val WidgetInnerRadius = 8.dp

@Composable
fun widgetContainerModifier(): GlanceModifier =
    GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .background(WidgetColors.current.surface)
        .cornerRadius(widgetCornerRadius(Build.VERSION.SDK_INT))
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
                color = WidgetColors.current.ink,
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
                color = WidgetColors.current.soft,
                fontSize = 12.sp,
            ),
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        Text(
            text = context.getString(R.string.widget_reconfigure),
            style = TextStyle(
                color = WidgetColors.current.action,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}

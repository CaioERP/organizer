package com.personalorganizer.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Conjunto de ícones do app: grade de 24, traço de 1,75, pontas e junções redondas.
 * O traço é preto no vetor; quem desenha (`Icon`) aplica a cor.
 */
object OrganizerIcons {
    val Lock by lazy {
        icon(
            "Lock",
            "M7 11 H17 A2 2 0 0 1 19 13 V18 A2 2 0 0 1 17 20 H7 A2 2 0 0 1 5 18 V13 A2 2 0 0 1 7 11 Z",
            "M8 11 V8 A4 4 0 0 1 16 8 V11",
        )
    }
    val Back by lazy { icon("Back", "M19 12 H5", "M11 6 L5 12 L11 18") }
    val Close by lazy { icon("Close", "M6 6 L18 18", "M18 6 L6 18") }
    val Previous by lazy { icon("Previous", "M15 6 L9 12 L15 18") }
    val Next by lazy { icon("Next", "M9 6 L15 12 L9 18") }
    val More by lazy { icon("More", dots = listOf(12f to 5f, 12f to 12f, 12f to 19f)) }
    val Settings by lazy {
        icon(
            "Settings",
            "M4 6 H20", "M4 12 H20", "M4 18 H20",
            dots = listOf(15f to 6f, 9f to 12f, 14f to 18f),
        )
    }
    val Search by lazy {
        icon("Search", "M11 4 A7 7 0 1 0 11 18 A7 7 0 1 0 11 4 Z", "M16 16 L20 20")
    }
    val Check by lazy { icon("Check", "M5 12.5 L9.5 17 L19 7.5") }
    val Skip by lazy { icon("Skip", "M5 5 L14 12 L5 19 Z", "M18 5 V19") }
    val Note by lazy {
        icon(
            "Note",
            "M5 6 A2 2 0 0 1 7 4 H17 A2 2 0 0 1 19 6 V18 A2 2 0 0 1 17 20 H7 A2 2 0 0 1 5 18 Z",
            "M9 9 H15", "M9 13 H15", "M9 17 H12",
        )
    }
    val Link by lazy {
        icon(
            "Link",
            "M10 13 A5 5 0 0 0 17.54 13.54 L20.54 10.54 A5 5 0 0 0 13.47 3.47 L11.75 5.18",
            "M14 11 A5 5 0 0 0 6.46 10.46 L3.46 13.46 A5 5 0 0 0 10.53 20.53 L12.24 18.82",
        )
    }
    val Task by lazy {
        icon(
            "Task",
            "M6 4 H18 A2 2 0 0 1 20 6 V18 A2 2 0 0 1 18 20 H6 A2 2 0 0 1 4 18 V6 A2 2 0 0 1 6 4 Z",
            "M8.5 12.5 L11 15 L15.5 9.5",
        )
    }
    val Reminder by lazy {
        icon(
            "Reminder",
            "M18 16 V11 A6 6 0 0 0 6 11 V16 L4 18 H20 Z",
            "M10 21 A2 2 0 0 0 14 21",
        )
    }
    val Date by lazy {
        icon(
            "Date",
            "M5 6 A2 2 0 0 1 7 4 H17 A2 2 0 0 1 19 6 V19 A2 2 0 0 1 17 21 H7 A2 2 0 0 1 5 19 Z",
            "M5 10 H19", "M8.5 2.5 V5.5", "M15.5 2.5 V5.5",
            dots = listOf(12f to 15.5f),
        )
    }
    val List by lazy {
        icon(
            "List",
            "M9 6 H20", "M9 12 H20", "M9 18 H20",
            dots = listOf(4.5f to 6f, 4.5f to 12f, 4.5f to 18f),
        )
    }
    val Watch by lazy {
        icon(
            "Watch",
            "M2 12 C2 12 5.5 5 12 5 C18.5 5 22 12 22 12 C22 12 18.5 19 12 19 C5.5 19 2 12 2 12 Z",
            "M12 9 A3 3 0 1 0 12 15 A3 3 0 1 0 12 9 Z",
        )
    }
    val Debt by lazy {
        icon(
            "Debt",
            "M4 8 H19", "M15 4 L19 8 L15 12",
            "M20 16 H5", "M9 12 L5 16 L9 20",
        )
    }
    val Flame by lazy {
        icon(
            "Flame",
            "M12 3 C13 6.5 17 8.5 17 13 A5 5 0 0 1 7 13 C7 11 8 9.8 9 8.8 C9 10.5 9.7 11.3 10.5 11.5 C10.3 8 10.8 5.5 12 3 Z",
        )
    }
    val Photo by lazy {
        icon(
            "Photo",
            "M5 4 H19 A2 2 0 0 1 21 6 V18 A2 2 0 0 1 19 20 H5 A2 2 0 0 1 3 18 V6 A2 2 0 0 1 5 4 Z",
            "M3 16 L8 11 L12 15 L15 12 L21 18",
            dots = listOf(8.5f to 8f),
        )
    }
    val Edit by lazy {
        icon(
            "Edit",
            "M4 20 L5 16 L16.5 4.5 A2.1 2.1 0 0 1 19.5 7.5 L8 19 Z",
            "M14.5 6.5 L17.5 9.5",
        )
    }
    val Delete by lazy {
        icon(
            "Delete",
            "M4 7 H20", "M9 7 V4 H15 V7", "M6 7 L7 20 H17 L18 7",
            "M10 11 V16", "M14 11 V16",
        )
    }
    val Add by lazy { icon("Add", "M12 5 V19", "M5 12 H19") }
    val Minus by lazy { icon("Minus", "M5 12 H19") }
    val Star by lazy {
        icon("Star", "M12 3.5 L14.6 9 L20.5 9.7 L16.1 13.8 L17.3 19.6 L12 16.7 L6.7 19.6 L7.9 13.8 L3.5 9.7 L9.4 9 Z")
    }
    val ExpandMore by lazy { icon("ExpandMore", "M6 9 L12 15 L18 9") }
    val ChevronRight by lazy { icon("ChevronRight", "M9 6 L15 12 L9 18") }
    val ArrowUp by lazy { icon("ArrowUp", "M12 19 V5", "M6 11 L12 5 L18 11") }
    val ArrowDown by lazy { icon("ArrowDown", "M12 5 V19", "M6 13 L12 19 L18 13") }
    val DragHandle by lazy { icon("DragHandle", "M5 8 H19", "M5 12 H19", "M5 16 H19") }
    val Clock by lazy {
        icon("Clock", "M12 3 A9 9 0 1 0 12 21 A9 9 0 1 0 12 3 Z", "M12 7 V12 L15 14")
    }
    val Dumbbell by lazy {
        icon(
            "Dumbbell",
            "M2.5 12 H21.5",
            "M6.5 7.5 V16.5",
            "M17.5 7.5 V16.5",
            "M4 9.5 V14.5",
            "M20 9.5 V14.5",
        )
    }
    val Swap by lazy {
        icon(
            "Swap",
            "M7 4 V18",
            "M3 8 L7 4 L11 8",
            "M17 20 V6",
            "M13 16 L17 20 L21 16",
        )
    }
    val Play by lazy {
        icon("Play", "M7 5 L19 12 L7 19 Z")
    }
    val Stopwatch by lazy {
        icon(
            "Stopwatch",
            "M12 6 A7.5 7.5 0 1 0 12 21 A7.5 7.5 0 1 0 12 6 Z",
            "M9.5 2.5 H14.5",
            "M12 2.5 V6",
            "M12 10 V13.5 L14.5 15",
            "M17.5 7.5 L19.5 5.5",
        )
    }
    val Measure by lazy {
        icon(
            "Measure",
            "M4 9 H20 A1 1 0 0 1 21 10 V15 A1 1 0 0 1 20 16 H4 A1 1 0 0 1 3 15 V10 A1 1 0 0 1 4 9 Z",
            "M7.5 9 V12",
            "M12 9 V13",
            "M16.5 9 V12",
        )
    }

    // Abas da barra inferior.
    val Today by lazy {
        icon("Today", "M12 3.6 A8.4 8.4 0 1 0 12 20.4 A8.4 8.4 0 1 0 12 3.6 Z", "M12 7.7 V12 L14.9 14.4")
    }
    val Days by lazy {
        icon(
            "Days",
            "M5 6 A2 2 0 0 1 7 4 H17 A2 2 0 0 1 19 6 V19 A2 2 0 0 1 17 21 H7 A2 2 0 0 1 5 19 Z",
            "M5 10 H19", "M8.5 2.5 V5.5", "M15.5 2.5 V5.5",
        )
    }
    val Brain by lazy {
        icon("Brain", "M6 3.8 H14.9 L18.2 7.2 V20.2 H6 Z", "M9.1 11 H15.1", "M9.1 14.9 H13.2")
    }
    val Progress by lazy {
        icon("Progress", "M4.3 19.2 V11", "M10.3 19.2 V5.3", "M16.3 19.2 V13", "M2.4 19.2 H21.6")
    }
}

/** Nome e vetor de cada ícone, para testes e inspeção. */
val OrganizerIcons.all: List<Pair<String, ImageVector>>
    get() = listOf(
        "Back" to Back, "Close" to Close, "Previous" to Previous, "Next" to Next,
        "More" to More, "Settings" to Settings, "Search" to Search, "Check" to Check,
        "Skip" to Skip, "Note" to Note, "Link" to Link, "Task" to Task,
        "Reminder" to Reminder, "Date" to Date, "List" to List, "Watch" to Watch,
        "Debt" to Debt, "Flame" to Flame, "Photo" to Photo, "Edit" to Edit,
        "Delete" to Delete, "Add" to Add, "Minus" to Minus, "Clock" to Clock, "Today" to Today,
        "Days" to Days, "Brain" to Brain, "Progress" to Progress,
        "Star" to Star, "ExpandMore" to ExpandMore, "ChevronRight" to ChevronRight,
        "DragHandle" to DragHandle, "ArrowUp" to ArrowUp, "ArrowDown" to ArrowDown,
        "Dumbbell" to Dumbbell, "Swap" to Swap, "Play" to Play,
        "Stopwatch" to Stopwatch, "Measure" to Measure,
    )

private const val STROKE_WIDTH = 1.75f
private const val DOT_RADIUS = 1.5f

private fun icon(
    name: String,
    vararg strokes: String,
    dots: List<Pair<Float, Float>> = emptyList(),
): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    val ink = SolidColor(Color.Black)
    strokes.forEach { d ->
        builder.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            stroke = ink,
            strokeLineWidth = STROKE_WIDTH,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    dots.forEach { (cx, cy) ->
        val r = DOT_RADIUS
        val d = "M ${cx - r} $cy A $r $r 0 1 0 ${cx + r} $cy A $r $r 0 1 0 ${cx - r} $cy Z"
        builder.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = ink,
            stroke = ink,
            strokeLineWidth = 0.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

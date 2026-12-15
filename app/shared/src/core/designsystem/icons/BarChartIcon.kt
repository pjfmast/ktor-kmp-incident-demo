package incident.client.core.designsystem.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Outlined bar chart (Material Symbols "bar_chart" style), used for the statistics tab. */
val BarChartIcon: ImageVector
    get() {
        if (_BarChart != null) {
            return _BarChart!!
        }
        _BarChart = ImageVector.Builder(
            name = "BarChart",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 960f,
            viewportHeight = 960f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                // Right bar (short)
                moveTo(640f, 800f)
                verticalLineToRelative(-320f)
                horizontalLineToRelative(160f)
                verticalLineToRelative(320f)
                close()
                moveTo(680f, 760f)
                horizontalLineToRelative(80f)
                verticalLineToRelative(-240f)
                horizontalLineToRelative(-80f)
                close()
                // Middle bar (tall)
                moveTo(400f, 800f)
                verticalLineToRelative(-640f)
                horizontalLineToRelative(160f)
                verticalLineToRelative(640f)
                close()
                moveTo(440f, 760f)
                horizontalLineToRelative(80f)
                verticalLineToRelative(-560f)
                horizontalLineToRelative(-80f)
                close()
                // Left bar (medium)
                moveTo(160f, 800f)
                verticalLineToRelative(-440f)
                horizontalLineToRelative(160f)
                verticalLineToRelative(440f)
                close()
                moveTo(200f, 760f)
                horizontalLineToRelative(80f)
                verticalLineToRelative(-360f)
                horizontalLineToRelative(-80f)
                close()
            }
        }.build()

        return _BarChart!!
    }

@Suppress("ObjectPropertyName")
private var _BarChart: ImageVector? = null

/** Filled bar chart, used for the selected statistics tab. */
val BarChartFilledIcon: ImageVector
    get() {
        if (_BarChartFilled != null) {
            return _BarChartFilled!!
        }
        _BarChartFilled = ImageVector.Builder(
            name = "BarChartFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 960f,
            viewportHeight = 960f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(640f, 800f)
                verticalLineToRelative(-320f)
                horizontalLineToRelative(160f)
                verticalLineToRelative(320f)
                close()
                moveTo(400f, 800f)
                verticalLineToRelative(-640f)
                horizontalLineToRelative(160f)
                verticalLineToRelative(640f)
                close()
                moveTo(160f, 800f)
                verticalLineToRelative(-440f)
                horizontalLineToRelative(160f)
                verticalLineToRelative(440f)
                close()
            }
        }.build()

        return _BarChartFilled!!
    }

@Suppress("ObjectPropertyName")
private var _BarChartFilled: ImageVector? = null

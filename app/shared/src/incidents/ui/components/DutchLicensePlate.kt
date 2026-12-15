package incident.client.incidents.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.insert
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import incident.client.core.designsystem.components.rememberSyncedTextFieldState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

const val LICENSE_PLATE_LENGTH = 6

private val PlateYellow = Color(0xFFF7C500)
private val PlateBlue = Color(0xFF003399)
private val PlateBlack = Color(0xFF111111)

private val PlateTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Bold,
    fontSize = 30.sp,
    letterSpacing = 2.sp,
    color = PlateBlack,
    textAlign = TextAlign.Center
)

/**
 * The dimensions of a plate: [Regular] for input and detail screens, [Compact] for a line in a list.
 */
enum class PlateSize(
    val height: Dp,
    val cornerRadius: Dp,
    val borderWidth: Dp,
    val bandWidth: Dp,
    val bandPadding: Dp,
    val starsSize: Dp,
    val countryFontSize: TextUnit,
    val textPadding: Dp,
    val fontSize: TextUnit,
    val letterSpacing: TextUnit
) {
    Regular(64.dp, 8.dp, 3.dp, 34.dp, 6.dp, 20.dp, 13.sp, 8.dp, 30.sp, 2.sp),
    Compact(24.dp, 4.dp, 1.5.dp, 13.dp, 2.dp, 8.dp, 6.sp, 4.dp, 13.sp, 0.5.sp)
}

/**
 * Formats a plate the Dutch way, with dashes between groups of letters and digits:
 * "AB123C" -> "AB-123-C", "12ABC3" -> "12-ABC-3", "ABCD12" -> "AB-CD-12".
 */
fun formatDutchLicensePlate(plate: String): String =
    // insert from right to left, so the earlier positions stay valid
    dashPositions(plate).foldRight(plate) { position, formatted ->
        formatted.substring(0, position) + "-" + formatted.substring(position)
    }

/**
 * The indices in [plate] before which a dash goes. A dash separates letters from digits; the older
 * sidecodes (XX-XX-99, 99-XX-XX, ...) have two adjacent groups of the same type, which are split 2-2.
 */
private fun dashPositions(plate: CharSequence): List<Int> {
    if (plate.length < 2) return emptyList()

    val transitions = (1 until plate.length).filter { plate[it].isDigit() != plate[it - 1].isDigit() }
    return when (transitions.size) {
        2 -> transitions
        1 -> {
            val split = transitions.single()
            when {
                split == 4 -> listOf(2, 4)  // XXXX99 -> XX-XX-99
                split == 2 && plate.length > 4 -> listOf(2, 4)  // 99XXXX -> 99-XX-XX
                else -> transitions
            }
        }
        else -> emptyList()
    }
}

/**
 * Applied to every edit, also while the keyboard is still composing, so the field never holds
 * lowercase letters, dashes or more than [LICENSE_PLATE_LENGTH] characters.
 */
private object LicensePlateInputTransformation : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        // Change one character at a time (from the end, so indices stay valid): the buffer then keeps
        // the cursor in the right place, which replacing the whole text would not.
        for (index in length - 1 downTo 0) {
            val char = charAt(index)
            when {
                char in 'a'..'z' -> replace(index, index + 1, char.uppercase())
                char !in 'A'..'Z' && char !in '0'..'9' -> delete(index, index + 1)
            }
        }
        if (length > LICENSE_PLATE_LENGTH) {
            delete(LICENSE_PLATE_LENGTH, length)
        }
    }
}

/**
 * Only shows the dashes; the text in the field (and the cursor) stays without dashes.
 */
private object LicensePlateOutputTransformation : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        dashPositions(asCharSequence()).asReversed().forEach { position ->
            insert(position, "-")
        }
    }
}

/**
 * The look of a Dutch license plate: yellow with a black border and the blue EU band with "NL".
 */
@Composable
private fun DutchLicensePlateFrame(
    modifier: Modifier = Modifier,
    size: PlateSize = PlateSize.Regular,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(size.cornerRadius)
    Row(
        modifier = modifier
            .height(size.height)
            .clip(shape)
            .background(PlateYellow)
            .border(size.borderWidth, PlateBlack, shape)
            .padding(size.borderWidth)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(size.bandWidth)
                .clip(RoundedCornerShape(topStart = size.cornerRadius - size.borderWidth, bottomStart = size.cornerRadius - size.borderWidth))
                .background(PlateBlue)
                .padding(vertical = size.bandPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            EuStars(modifier = Modifier.size(size.starsSize))
            Text(
                text = "NL",
                color = Color.White,
                fontSize = size.countryFontSize,
                lineHeight = size.countryFontSize,
                fontWeight = FontWeight.Bold
            )
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f)
                .padding(horizontal = size.textPadding),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

// The circle of twelve yellow stars of the EU flag, drawn as dots
@Composable
private fun EuStars(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2 * 0.8f
        val starRadius = size.minDimension * 0.07f
        repeat(12) { index ->
            val angle = 2 * PI * index / 12
            drawCircle(
                color = PlateYellow,
                radius = starRadius,
                center = Offset(
                    x = center.x + radius * cos(angle).toFloat(),
                    y = center.y + radius * sin(angle).toFloat()
                )
            )
        }
    }
}

/**
 * A text field that looks like a Dutch license plate. [value] holds the plate without dashes;
 * the dashes are only shown.
 */
@Composable
fun DutchLicensePlateInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val state = rememberSyncedTextFieldState(value, onValueChange)

    DutchLicensePlateFrame(modifier = modifier) {
        BasicTextField(
            state = state,
            modifier = Modifier.fillMaxWidth(),
            inputTransformation = LicensePlateInputTransformation,
            outputTransformation = LicensePlateOutputTransformation,
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = PlateTextStyle,
            cursorBrush = SolidColor(PlateBlack),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done
            ),
            decorator = { innerTextField ->
                Box(contentAlignment = Alignment.Center) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = PlateTextStyle.copy(color = PlateBlack.copy(alpha = 0.3f))
                        )
                    }
                    innerTextField()
                }
            }
        )
    }
}

/**
 * A read-only Dutch license plate, e.g. on the detail screen of an incident.
 */
@Composable
fun DutchLicensePlate(
    plate: String,
    modifier: Modifier = Modifier,
    size: PlateSize = PlateSize.Regular
) {
    DutchLicensePlateFrame(modifier = modifier, size = size) {
        Text(
            text = formatDutchLicensePlate(plate),
            style = PlateTextStyle.copy(fontSize = size.fontSize, letterSpacing = size.letterSpacing),
            maxLines = 1
        )
    }
}

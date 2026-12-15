package incident.client.core.designsystem.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import incident.client.core.designsystem.theme.BorderColor
import incident.client.core.designsystem.theme.ContainerColor
import incident.client.core.designsystem.theme.ErrorColor
import incident.client.core.designsystem.theme.ErrorContainerColor
import incident.client.core.designsystem.theme.PlaceholderColor
import incident.client.core.designsystem.theme.PrimaryColor
import incident.client.core.designsystem.theme.TextColor

@Composable
fun IncidentsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    isError: Boolean = false,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions? = null,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val effectiveKeyboardOptions = keyboardOptions ?: if (isPassword) {
        KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)
    } else {
        KeyboardOptions.Default
    }
    val fieldModifier = modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
    val shape = RoundedCornerShape(12.dp)
    val colors = TextFieldDefaults.colors(
        focusedContainerColor = ContainerColor,
        unfocusedContainerColor = ContainerColor,
        disabledContainerColor = ContainerColor,
        errorContainerColor = ErrorContainerColor,
        focusedIndicatorColor = PrimaryColor,
        unfocusedIndicatorColor = BorderColor,
        errorIndicatorColor = ErrorColor,
        focusedTextColor = TextColor,
        unfocusedTextColor = TextColor,
        cursorColor = PrimaryColor,
        focusedPlaceholderColor = PlaceholderColor,
        unfocusedPlaceholderColor = PlaceholderColor
    )

    if (isPassword) {
        val state = rememberSyncedTextFieldState(value, onValueChange)
        val action = keyboardActions.actionFor(effectiveKeyboardOptions.imeAction)
        OutlinedSecureTextField(
            state = state,
            placeholder = { Text(placeholder) },
            modifier = fieldModifier,
            keyboardOptions = effectiveKeyboardOptions,
            onKeyboardAction = KeyboardActionHandler { performDefaultAction ->
                if (action == null) {
                    performDefaultAction()
                } else {
                    action(object : KeyboardActionScope {
                        override fun defaultKeyboardAction(imeAction: ImeAction) {
                            if (imeAction == effectiveKeyboardOptions.imeAction) performDefaultAction()
                        }
                    })
                }
            },
            isError = isError,
            shape = shape,
            colors = colors
        )
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder) },
            modifier = fieldModifier,
            singleLine = singleLine,
            keyboardOptions = effectiveKeyboardOptions,
            keyboardActions = keyboardActions,
            isError = isError,
            shape = shape,
            colors = colors
        )
    }
}

private fun KeyboardActions.actionFor(imeAction: ImeAction): (KeyboardActionScope.() -> Unit)? = when (imeAction) {
    ImeAction.Done -> onDone
    ImeAction.Go -> onGo
    ImeAction.Next -> onNext
    ImeAction.Previous -> onPrevious
    ImeAction.Search -> onSearch
    ImeAction.Send -> onSend
    else -> null
}
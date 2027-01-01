package com.truckbudget.app.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.truckbudget.app.ui.theme.Ledger

/** Text field colours for a ruled line: no fill, only the rule beneath. */
@Composable
fun ruledFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    errorContainerColor = Color.Transparent,
    unfocusedIndicatorColor = MaterialTheme.colorScheme.outline,
    focusedIndicatorColor = Ledger.colors.ruleStrong,
)

/**
 * A Material filled text field written on a ruled line. Its text, label and suffix sit on the
 * slip's single page margin: the default 16dp side padding is removed, so the suffix ends at
 * the right rule. Helper and error lines go below it as a [FieldNote], on the same margin;
 * [errorMessage] marks the line red and is what TalkBack says about the field.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    textStyle: TextStyle = LocalTextStyle.current,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    errorMessage: String? = null,
    suffix: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val isError = errorMessage != null
    val interactionSource = remember { MutableInteractionSource() }
    val colors = ruledFieldColors()
    val textColor = MaterialTheme.colorScheme.onSurface
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.semantics { if (errorMessage != null) error(errorMessage) },
        textStyle = textStyle.merge(TextStyle(color = textColor)),
        singleLine = singleLine,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(if (isError) MaterialTheme.colorScheme.error else Ledger.colors.ruleStrong),
    ) { innerTextField ->
        TextFieldDefaults.DecorationBox(
            value = value,
            innerTextField = innerTextField,
            enabled = true,
            singleLine = singleLine,
            visualTransformation = VisualTransformation.None,
            interactionSource = interactionSource,
            isError = isError,
            label = label?.let { { Text(it) } },
            suffix = suffix,
            colors = colors,
            contentPadding = if (label != null) {
                TextFieldDefaults.contentPaddingWithLabel(start = 0.dp, end = 0.dp)
            } else {
                TextFieldDefaults.contentPaddingWithoutLabel(start = 0.dp, end = 0.dp)
            },
        )
    }
}

/** A helper or error line under a field, on the slip's page margin. An error is read out as it appears. */
@Composable
fun FieldNote(text: String?, isError: Boolean, modifier: Modifier = Modifier) {
    if (text == null) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .padding(top = 4.dp)
            .then(if (isError) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
    )
}

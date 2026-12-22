package com.webjected.agentmesh.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.webjected.agentmesh.ui.theme.AgentMeshRadius

/**
 * Single-line Material 3 outlined input with strict layout stability:
 * - The field always scrolls horizontally for long input (like a browser URL bar).
 * - [label] and [placeholder] are locked to a single line (`maxLines = 1`, `softWrap = false`)
 *   so focusing an empty field never expands its height.
 * - [placeholder] matches [textStyle] so there is no typography jump when typing the first character.
 * - Secondary guidance lives in [supportingText], which remains visible regardless of focus.
 */
@Composable
fun AgentMeshOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = LocalTextStyle.current,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    enabled: Boolean = true,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
        placeholder = placeholder?.let { hint ->
            {
                Text(
                    text = hint,
                    style = textStyle,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        supportingText = supportingText?.let { helper ->
            {
                Text(
                    text = helper,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        trailingIcon = trailingIcon,
        singleLine = true,
        textStyle = textStyle,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        enabled = enabled,
        isError = isError,
        shape = AgentMeshRadius.CodeBlockShape,
        modifier = modifier.fillMaxWidth(),
    )
}

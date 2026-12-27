package app.openpulse.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.openpulse.ui.icon.Close
import app.openpulse.ui.icon.Search
import app.openpulse.ui.icon.SimpIcons
import app.openpulse.ui.theme.typo

/** A one-line search field: a search icon, the query, and an X that clears it once something is typed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchTextField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    // Set to run a search from the keyboard (Enter / the search key); null keeps the field filter-as-you-type.
    onSearch: (() -> Unit)? = null,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val colors =
        TextFieldDefaults.colors(
            focusedContainerColor = containerColor,
            unfocusedContainerColor = containerColor,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        )
    val interactionSource = remember { MutableInteractionSource() }
    // Not a TextField: that one is at least 56 dp high, which fills a top bar from edge to edge.
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.heightIn(min = 44.dp),
        singleLine = true,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = if (onSearch != null) KeyboardOptions(imeAction = ImeAction.Search) else KeyboardOptions.Default,
        keyboardActions =
            KeyboardActions(onSearch = {
                onSearch?.invoke()
                // Close the keyboard so the results are visible.
                keyboard?.hide()
                focusManager.clearFocus(force = true)
            }),
        textStyle = typo().labelMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        decorationBox = { field ->
            TextFieldDefaults.DecorationBox(
                value = query,
                innerTextField = field,
                enabled = true,
                singleLine = true,
                visualTransformation = VisualTransformation.None,
                interactionSource = interactionSource,
                placeholder = { Text(placeholder, style = typo().labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(SimpIcons.Search, contentDescription = null) },
                trailingIcon =
                    if (query.isNotEmpty()) {
                        {
                            Icon(
                                SimpIcons.Close,
                                contentDescription = null,
                                modifier =
                                    Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) { onQueryChange("") }
                                        .padding(6.dp),
                            )
                        }
                    } else {
                        null
                    },
                shape = shape,
                colors = colors,
                contentPadding = PaddingValues(vertical = 8.dp),
            )
        },
    )
}

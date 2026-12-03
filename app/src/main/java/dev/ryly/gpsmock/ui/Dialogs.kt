package dev.ryly.gpsmock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.ryly.gpsmock.data.LatLng
import dev.ryly.gpsmock.data.Place
import dev.ryly.gpsmock.data.recency
import java.text.DateFormat
import java.util.Date

/** Adds a saved place by typing (or pasting) its coordinates. */
@Composable
fun AddPlaceDialog(initial: LatLng?, onDismiss: () -> Unit, onSave: (LatLng, String) -> Unit) {
    // Prefilled with the current pin, fully selected so typing or pasting replaces it.
    var coords by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val text = initial?.format() ?: ""
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    var name by rememberSaveable { mutableStateOf("") }
    val parsed = LatLng.parse(coords.text)
    val showError = coords.text.isNotBlank() && parsed == null
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Add, null) },
        title = { Text("Add place") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = coords,
                    onValueChange = { coords = it },
                    label = { Text("Latitude, longitude") },
                    placeholder = { Text("37.7749, -122.4194") },
                    singleLine = true,
                    isError = showError,
                    supportingText = { if (showError) Text("Use “lat, lng”, e.g. 37.7749, -122.4194") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.focusRequester(focus),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { parsed?.let { onSave(it, name) } }),
                )
            }
        },
        confirmButton = { TextButton(onClick = { parsed?.let { onSave(it, name) } }, enabled = parsed != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks for a name when starring a place; also used to rename one. */
@Composable
fun NameDialog(location: LatLng, initial: String, isNew: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var label by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Star, null) },
        title = { Text(if (isNew) "Save place" else "Rename place") },
        text = {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Name") },
                singleLine = true,
                supportingText = { Text(location.format()) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(label) }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(label) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Small drag handle for the peeking places sheet. */
@Composable
fun SheetHandle() {
    Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
        Surface(
            Modifier.size(width = 32.dp, height = 4.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        ) {}
    }
}

/** Height of [SheetHandle] plus the places header, i.e. what peeks above the navigation bar. */
val SheetPeekContentHeight = 16.dp + 56.dp

/**
 * Contents of the places sheet: a header (tap to open) with an Add button, then starred places
 * plus the most recent ones, newest first. Swipe an entry away to delete it.
 */
@Composable
fun PlacesSheetContent(
    listAlpha: Float,
    places: List<Place>,
    onHeaderClick: () -> Unit,
    onAdd: () -> Unit,
    onSelect: (Place) -> Unit,
    onToggleFavorite: (Place) -> Unit,
    onRename: (Place) -> Unit,
    onDelete: (Place) -> Unit,
) {
    val shown = places.sortedByDescending { it.recency }
    Column(Modifier.navigationBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clickable(interactionSource = null, indication = null, onClickLabel = "Open places", onClick = onHeaderClick)
                .padding(start = 24.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Places", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = onAdd, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                Icon(Icons.Rounded.Add, null, Modifier.size(ButtonDefaults.IconSize))
                Box(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Add")
            }
        }
        if (shown.isEmpty()) {
            Box(Modifier.alpha(listAlpha).fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
                Text("Places you mock or save show up here", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.alpha(listAlpha), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(shown, key = { it.id }) { place ->
                    PlaceRow(
                        place = place,
                        onSelect = { onSelect(place) },
                        onToggleFavorite = { onToggleFavorite(place) },
                        onRename = { onRename(place) },
                        onDelete = { onDelete(place) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(
    place: Place,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Settle into "dismissed" after a short drag (the default is 56dp).
    val density = LocalDensity.current
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { with(density) { 24.dp.toPx() } })
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        onDismiss = {
            // Starred places ask for confirmation first, so slide the row back in meanwhile.
            if (place.favorite) scope.launch { state.reset() }
            onDelete()
        },
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Rounded.Delete, "Delete", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        ListItem(
            modifier = Modifier.clickable(onClick = onSelect),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            headlineContent = {
                Text(place.label ?: place.location.format(), fontFamily = if (place.label == null) FontFamily.Monospace else null)
            },
            supportingContent = {
                Text(
                    if (place.label != null) place.location.format()
                    else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(place.recency))
                )
            },
            trailingContent = {
                Row {
                    if (place.favorite) {
                        IconButton(onClick = onRename) { Icon(Icons.Rounded.Edit, "Rename") }
                    }
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            if (place.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            if (place.favorite) "Unstar" else "Star",
                            tint = if (place.favorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                        )
                    }
                }
            },
        )
    }
}

/** Confirms unstarring or deleting a starred place. */
@Composable
fun ConfirmRemoveDialog(place: Place, delete: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val name = place.label ?: place.location.format()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (delete) Icons.Rounded.Delete else Icons.Rounded.StarBorder, null) },
        title = { Text(if (delete) "Delete starred place?" else "Remove from starred?") },
        text = {
            Text(
                if (delete) "“$name” will be deleted from your places."
                else "“$name” will no longer be starred."
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(if (delete) "Delete" else "Remove") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

package dev.ryly.gpsmock

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ryly.gpsmock.data.LatLng
import dev.ryly.gpsmock.data.Place
import dev.ryly.gpsmock.data.PlacesRepository
import dev.ryly.gpsmock.data.lastMocked
import dev.ryly.gpsmock.ui.theme.MockGpsTheme

/**
 * Small dialog, opened from the Quick Settings tile, for mocking one of the starred places (or the
 * last mocked one) without opening the map.
 */
class PlacePickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = PlacesRepository(this)
        setContent {
            MockGpsTheme {
                val places by remember { repo.places }.collectAsStateWithLifecycle(emptyList())
                val mocked by MockLocationService.mocked.collectAsStateWithLifecycle()
                PlacePicker(
                    places = places,
                    mocked = mocked,
                    onPick = ::mock,
                    onStop = { MockLocationService.stop(this); finish() },
                    onOpenApp = ::openApp,
                    onDismiss = ::finish,
                )
            }
        }
    }

    private fun mock(location: LatLng) {
        if (!MockLocationService.isMockAppSelected(this)) return openApp()
        MockLocationService.start(this, location)
        finish()
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

@Composable
private fun PlacePicker(
    places: List<Place>,
    mocked: LatLng?,
    onPick: (LatLng) -> Unit,
    onStop: () -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val starred = places.filter { it.favorite }.sortedBy { it.label?.lowercase() ?: it.location.format() }
    // The last mocked place is offered too when it isn't starred, since that's what the tile toggles.
    val last = places.lastMocked()?.takeUnless { it.favorite }
    // Drawn by hand rather than with a Dialog window so the scrim covers the system bars too.
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
                    .clickable(interactionSource = null, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            shown,
            modifier = Modifier.safeDrawingPadding().padding(24.dp),
            enter = fadeIn() + scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec(), initialScale = 0.9f),
        ) {
        Surface(
            // Swallow taps so only the scrim dismisses.
            Modifier.widthIn(max = 400.dp).clickable(interactionSource = null, indication = null) {},
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(vertical = 24.dp)) {
                Text(
                    "Mock location",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Text(
                    if (mocked != null) "Mocking ${places.find { it.location.sameAs(mocked) }?.label ?: mocked.format()}"
                    else "Not mocking",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
                if (starred.isEmpty() && last == null) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "Star places in the app to pick them here",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(Modifier.heightIn(max = 400.dp).padding(top = 8.dp)) {
                        last?.let { item(key = "last") { PlaceItem(it, isLast = true, mocked, onPick) } }
                        items(starred, key = { it.id }) { PlaceItem(it, isLast = false, mocked, onPick) }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = onOpenApp) { Text("Open map") }
                    Box(Modifier.weight(1f))
                    if (mocked != null) TextButton(onClick = onStop) { Text("Stop") }
                    else TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
        }
        }
    }
}

@Composable
private fun PlaceItem(place: Place, isLast: Boolean, mocked: LatLng?, onPick: (LatLng) -> Unit) {
    val active = mocked?.sameAs(place.location) == true
    ListItem(
        // Extra 8dp on top of ListItem's own 16dp lines the text up with the 24dp dialog title.
        modifier = Modifier
            .clickable { onPick(place.location) }
            .background(if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .padding(horizontal = 8.dp),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            Text(
                place.label ?: place.location.format(),
                fontFamily = if (place.label == null) FontFamily.Monospace else null,
                maxLines = 1,
            )
        },
        supportingContent = {
            Text(if (isLast) "Last mocked" else place.location.format(), maxLines = 1)
        },
    )
}

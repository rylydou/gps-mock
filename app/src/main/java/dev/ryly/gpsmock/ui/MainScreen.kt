package dev.ryly.gpsmock.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ryly.gpsmock.MainViewModel
import dev.ryly.gpsmock.PinKind
import dev.ryly.gpsmock.data.LatLng
import dev.ryly.gpsmock.data.Place
import dev.ryly.gpsmock.data.lastMocked
import kotlinx.coroutines.launch
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.map.MapUiOptions
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.overlay.AttributionLinks
import org.maplibre.compose.overlay.attributions
import org.maplibre.compose.overlay.DisappearingCompassButton
import org.maplibre.compose.overlay.DisappearingScaleBar
import org.maplibre.compose.overlay.GeographicLayout
import org.maplibre.compose.overlay.PointerPinButton
import org.maplibre.compose.overlay.PointerPinButtonStyle
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position

private const val STYLE_LIGHT = "https://tiles.openfreemap.org/styles/liberty"
private const val STYLE_DARK = "https://tiles.openfreemap.org/styles/dark"

/** Zoom used when the map jumps to a location: roughly a 1000 ft scale bar. */
private const val FOCUS_ZOOM = 14.0

private fun LatLng.toPosition() = Position(longitude = lng, latitude = lat)

/** Map taps can land on a wrapped world copy; bring longitude back into ±180. */
private fun Position.toLatLng() = LatLng(latitude, ((longitude + 180.0) % 360.0 + 360.0) % 360.0 - 180.0)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }

    val pin by vm.pin.collectAsStateWithLifecycle()
    val pinKind by vm.pinKind.collectAsStateWithLifecycle()
    val real by vm.real.collectAsStateWithLifecycle()
    val mocked by vm.mocked.collectAsStateWithLifecycle()
    val places by vm.places.collectAsStateWithLifecycle()
    val hasPermission by vm.hasPermission.collectAsStateWithLifecycle()
    val mockAppSelected by vm.mockAppSelected.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    var showAdd by rememberSaveable { mutableStateOf(false) }
    /** Place being named: a fresh star (prompted immediately) or a rename. */
    var naming by remember { mutableStateOf<Naming?>(null) }
    /** Starred place awaiting confirmation before it is unstarred or deleted. */
    var confirmRemoval by remember { mutableStateOf<Removal?>(null) }

    fun toggleFavorite(location: LatLng, place: Place?) {
        if (place?.favorite == true) confirmRemoval = Removal(place, delete = false)
        else naming = Naming(location, place?.id, place?.label ?: "", isNew = true)
    }

    LifecycleResumeEffect(Unit) {
        vm.refreshStatus()
        onPauseOrDispose {}
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshStatus() }
    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            )
        }
    }

    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            vm.clearError()
        }
    }

    // --- Map ---------------------------------------------------------------------------------
    val initialFocus = remember { mocked ?: real }
    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(if (isSystemInDarkTheme()) STYLE_DARK else STYLE_LIGHT),
        initialCameraPosition = initialFocus
            ?.let { CameraPosition(center = it.toPosition(), zoom = FOCUS_ZOOM) }
            ?: CameraPosition(zoom = 1.5),
    ) {
        MapMarkers(
            real = real,
            pin = pin,
            mocked = mocked,
            starred = places.filter { it.favorite }.map { it.location },
            onSelect = { location, kind -> vm.select(location, kind) },
        )
    }
    var centeredOnReal by rememberSaveable { mutableStateOf(initialFocus != null) }

    fun flyTo(target: LatLng) = scope.launch {
        runCatching {
            mapState.animateCamera(
                CameraUpdate(center = target.toPosition(), zoom = FOCUS_ZOOM),
                CameraAnimation.Fly.Standard,
            )
        }
    }

    // The map opens on the real location as soon as the first fix arrives.
    LaunchedEffect(real) {
        val r = real
        if (!centeredOnReal && r != null) {
            centeredOnReal = true
            flyTo(r)
        }
    }

    val onTap by rememberUpdatedState<(LatLng) -> Unit> { vm.setPin(it) }
    val interactions = remember {
        MapInteractions {
            callbacks {
                // Unhandled, so taps on a marker reach that layer first.
                click {
                    onUnhandled { event ->
                        event.position?.let { onTap(it.toLatLng()) }
                        ClickResult.Consume
                    }
                }
            }
        }
    }

    // Double-tap and tap-drag zoom make every tap wait out the double-tap window before it
    // registers; without them a tap drops the pin immediately. Pinch zoom still works.
    val surfaceColor = MaterialTheme.colorScheme.surface
    val uiOptions = remember(surfaceColor) {
        MapUiOptions {
            loadColor = surfaceColor
            bindings {
                doubleTap { enabled = false }
                tapDrag { enabled = false }
            }
        }
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    var controlsHeight by remember { mutableStateOf(0.dp) }
    val controlsInset by animateDpAsState(controlsHeight, MaterialTheme.motionScheme.defaultSpatialSpec())

    // --- Places sheet ------------------------------------------------------------------------
    val sheetState = rememberStandardBottomSheetState(skipHiddenState = true)
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    val sheetExpanded = sheetState.targetValue == SheetValue.Expanded
    val peekHeight = SheetPeekContentHeight + navBottom
    fun collapseSheet() = scope.launch { sheetState.partialExpand() }
    BackHandler(enabled = sheetExpanded) { collapseSheet() }
    BackHandler(enabled = !sheetExpanded && pin != null) { vm.setPin(null) }

    fun select(location: LatLng, kind: PinKind) {
        vm.setPin(location, kind)
        collapseSheet()
        flyTo(location)
    }

    // The list fades in as the sheet opens, so nothing half-shows under the navigation bar.
    val listAlpha by animateFloatAsState(if (sheetExpanded) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec())

    val lastMocked = places.lastMocked()?.location

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        sheetPeekHeight = peekHeight,
        sheetDragHandle = { SheetHandle() },
        sheetContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        sheetContent = {
            PlacesSheetContent(
                listAlpha = listAlpha,
                places = places.filter { it.favorite } +
                    places.filter { !it.favorite && it.lastUsed > 0 }.sortedByDescending { it.lastUsed }.take(5),
                onHeaderClick = { scope.launch { if (sheetExpanded) sheetState.partialExpand() else sheetState.expand() } },
                onAdd = { showAdd = true },
                onSelect = { select(it.location, PinKind.Place) },
                onToggleFavorite = { toggleFavorite(it.location, it) },
                onRename = { naming = Naming(it.location, it.id, it.label ?: "", isNew = false) },
                onDelete = { if (it.favorite) confirmRemoval = Removal(it, delete = true) else vm.delete(it.id) },
            )
        },
    ) { _ ->
        Box(Modifier.fillMaxSize()) {
            MaplibreMap(
                modifier = Modifier.fillMaxSize(),
                state = mapState,
                viewportInsets = PaddingValues(top = statusTop, bottom = peekHeight),
                interactions = interactions,
                uiOptions = uiOptions,
                overlay = {
                    // Map controls along the top, clear of the status bar.
                    Box(Modifier.matchParentSize().padding(start = 8.dp, end = 4.dp, top = statusTop + 4.dp)) {
                        DisappearingScaleBar(
                            metersPerDp = { mapState.viewport?.metersPerDpAtCenter ?: 0.0 },
                            zoom = { mapState.cameraPosition.zoom },
                            modifier = Modifier.align(Alignment.TopStart).padding(top = 4.dp),
                            color = MaterialTheme.colorScheme.onSurface,
                            haloColor = MaterialTheme.colorScheme.surface,
                        )
                        Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
                            MapCredits(mapState.style.attributions())
                            DisappearingCompassButton()
                        }
                    }
                    // Edge pointers to the real and mocked locations while they are off screen.
                    GeographicLayout(
                        Modifier
                            .matchParentSize()
                            .padding(start = 12.dp, end = 12.dp, top = statusTop + 56.dp, bottom = controlsInset + 12.dp)
                    ) {
                        real?.let {
                            PointerPinButton(
                                targetPosition = it.toPosition(),
                                onClick = { flyTo(it) },
                                style = PointerPinButtonStyle(containerColor = MaterialTheme.colorScheme.primary, shadowElevation = 3.dp),
                                contentPadding = PaddingValues(10.dp),
                            ) { Icon(Icons.Rounded.Person, "Go to my location", tint = MaterialTheme.colorScheme.onPrimary) }
                        }
                        mocked?.let {
                            PointerPinButton(
                                targetPosition = it.toPosition(),
                                onClick = { flyTo(it) },
                                style = PointerPinButtonStyle(containerColor = MaterialTheme.colorScheme.tertiary, shadowElevation = 3.dp),
                                contentPadding = PaddingValues(10.dp),
                            ) { Icon(Icons.Rounded.Place, "Go to mocked location", tint = MaterialTheme.colorScheme.onTertiary) }
                        }
                    }
                },
            )

            // --- Setup prompts ---------------------------------------------------------------
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 56.dp)
                    .widthIn(max = 560.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(!hasPermission, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    SetupCard(
                        title = "Location permission",
                        body = "Needed to show where you really are.",
                        action = "Grant",
                    ) {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    }
                }
                AnimatedVisibility(!mockAppSelected, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    SetupCard(
                        title = "Select as mock location app",
                        body = "Developer options → Select mock location app → Mock GPS",
                        action = "Open",
                    ) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }
            }

            // --- Bottom: pin card beside the start/stop FAB, above the peeking sheet ------
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { controlsHeight = with(density) { it.height.toDp() } }
                    .padding(start = 16.dp, end = 16.dp, bottom = peekHeight + 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SnackbarHost(snackbar, Modifier.align(Alignment.CenterHorizontally))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1f)) {
                        androidx.compose.animation.AnimatedVisibility(
                            pin != null,
                            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
                            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
                        ) {
                            val p = pin ?: return@AnimatedVisibility
                            val place = places.find { it.location.sameAs(p) }
                            PinCard(
                                location = p,
                                title = when {
                                    mocked?.sameAs(p) == true -> "Mocking here"
                                    place?.label != null -> place.label
                                    pinKind == PinKind.Real -> "Real location"
                                    else -> "Dropped pin"
                                },
                                isFavorite = place?.favorite == true,
                                isMocked = mocked?.sameAs(p) == true,
                                isMocking = mocked != null,
                                onCopy = { clipboard.setText(AnnotatedString(p.format())) },
                                onToggleFavorite = { toggleFavorite(p, place) },
                                onMockHere = { vm.startMocking(p) },
                            )
                        }
                    }
                    StartStopFab(
                        running = mocked != null,
                        onClick = {
                            val target = pin ?: lastMocked
                            when {
                                mocked != null -> vm.stopMocking()
                                !mockAppSelected -> scope.launch { snackbar.showSnackbar("Select Mock GPS as the mock location app first") }
                                target != null -> {
                                    vm.startMocking(target)
                                    if (pin == null) flyTo(target)
                                }
                                else -> scope.launch { snackbar.showSnackbar("Tap the map to drop a pin") }
                            }
                        },
                    )
                }
            }
        }
    }

    if (showAdd) {
        AddPlaceDialog(
            initial = pin,
            onDismiss = { showAdd = false },
            onSave = { location, name ->
                showAdd = false
                vm.saveFavorite(null, location, name)
                select(location, PinKind.Place)
            },
        )
    }

    confirmRemoval?.let { r ->
        ConfirmRemoveDialog(
            place = r.place,
            delete = r.delete,
            onDismiss = { confirmRemoval = null },
            onConfirm = {
                if (r.delete) vm.delete(r.place.id) else vm.unfavorite(r.place.id)
                confirmRemoval = null
            },
        )
    }

    naming?.let { n ->
        NameDialog(
            location = n.location,
            initial = n.initial,
            isNew = n.isNew,
            onDismiss = { naming = null },
            onSave = {
                vm.saveFavorite(n.id, n.location, it)
                naming = null
            },
        )
    }
}

/** Info button that toggles the map data credits, which the tile licences require. */
@Composable
private fun MapCredits(attributions: List<String>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.Top) {
        AnimatedVisibility(expanded, enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End), exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End)) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.padding(top = 4.dp).widthIn(max = 280.dp),
            ) {
                AttributionLinks(
                    attributions,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                )
            }
        }
        IconButton(onClick = { expanded = !expanded }) {
            Icon(Icons.Outlined.Info, "Map credits", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private data class Removal(val place: Place, val delete: Boolean)

private data class Naming(val location: LatLng, val id: Long?, val initial: String, val isNew: Boolean)

/** Large start/stop button; switches colour and icon while mocking. */
@Composable
private fun StartStopFab(running: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (running) colors.tertiaryContainer else colors.primaryContainer,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val content by animateColorAsState(
        if (running) colors.onTertiaryContainer else colors.onPrimaryContainer,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    LargeFloatingActionButton(
        onClick = onClick,
        containerColor = container,
        contentColor = content,
        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
    ) {
        AnimatedContent(
            running,
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f)) },
            label = "fab",
        ) { isRunning ->
            Icon(
                if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = if (isRunning) "Stop mocking" else "Start mocking",
                modifier = Modifier.size(FloatingActionButtonDefaults.LargeIconSize),
            )
        }
    }
}

@Composable
private fun SetupCard(title: String, body: String, action: String, onAction: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.size(8.dp))
            FilledTonalButton(onClick = onAction) { Text(action) }
        }
    }
}

/** Compact info for the selected pin. Tapping the pin on the map again clears it. */
@Composable
private fun PinCard(
    location: LatLng,
    title: String,
    isFavorite: Boolean,
    isMocked: Boolean,
    isMocking: Boolean,
    onCopy: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMockHere: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isMocked) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        location.format(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        modifier = Modifier.clickable(onClickLabel = "Copy coordinates", onClick = onCopy),
                    )
                }
                IconToggleButton(checked = isFavorite, onCheckedChange = { onToggleFavorite() }) {
                    Icon(if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favourite")
                }
            }
            AnimatedVisibility(isMocking && !isMocked) {
                FilledTonalButton(onClick = onMockHere, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 12.dp)) {
                    Text("Mock here")
                }
            }
        }
    }
}

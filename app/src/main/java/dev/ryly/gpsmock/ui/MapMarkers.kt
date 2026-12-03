package dev.ryly.gpsmock.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.ryly.gpsmock.PinKind
import dev.ryly.gpsmock.data.LatLng
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import org.maplibre.compose.expressions.ast.Expression
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.image
import org.maplibre.compose.expressions.value.ImageValue
import org.maplibre.compose.expressions.value.SymbolAnchor
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.FeaturesClickHandler
import org.maplibre.compose.layers.SymbolLayer
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.GeoJsonSource
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.TransitionOptions
import org.maplibre.compose.util.MaplibreComposable
import kotlin.time.Duration

private val NoTransition = TransitionOptions(duration = Duration.ZERO)

/**
 * Markers drawn as map layers rather than Compose overlays, so the map renders them in the same
 * frame as the tiles and they never drift from the map while panning or zooming.
 *
 * Layers are declared bottom to top: pulse, starred, real, mocked, dropped pin.
 */
@Composable
@MaplibreComposable
fun MapMarkers(
    real: LatLng?,
    pin: LatLng?,
    mocked: LatLng?,
    starred: List<LatLng>,
    onSelect: (LatLng, PinKind) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val pinIcon = image(rememberVectorPainter(Icons.Rounded.Place), size = DpSize(48.dp, 48.dp), drawAsSdf = true)
    val personIcon = image(rememberVectorPainter(Icons.Rounded.Person), size = DpSize(16.dp, 16.dp), drawAsSdf = true)
    val starIcon = image(rememberVectorPainter(Icons.Rounded.Star), size = DpSize(12.dp, 12.dp), drawAsSdf = true)
    // Tapping any marker selects its exact location rather than the tapped point.
    val select: FeaturesClickHandler = { features ->
        features.firstOrNull()?.properties?.let { props ->
            val kind = PinKind.valueOf(props["kind"]!!.jsonPrimitive.content)
            onSelect(LatLng(props["lat"]!!.jsonPrimitive.double, props["lng"]!!.jsonPrimitive.double), kind)
            ClickResult.Consume
        } ?: ClickResult.Pass
    }

    // Pulse radiating from wherever the device currently reports being.
    PulseLayer(mocked ?: real, if (mocked != null) colors.tertiary else colors.primary)

    // Saved places: small tonal dots with a star.
    val starredSource = pointsSource(starred, PinKind.Place)
    CircleLayer(
        id = "starred-dot",
        source = starredSource,
        radius = const(10.dp),
        color = const(colors.secondaryContainer),
        strokeColor = const(colors.surface),
        strokeWidth = const(2.dp),
        onClick = select,
    )
    SymbolLayer(
        id = "starred-star",
        source = starredSource,
        iconImage = starIcon,
        iconColor = const(colors.onSecondaryContainer),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    // Real location: a person badge.
    val realSource = pointsSource(listOfNotNull(real), PinKind.Real)
    CircleLayer(
        id = "real-dot",
        source = realSource,
        radius = const(13.dp),
        color = const(colors.primary),
        strokeColor = const(colors.surface),
        strokeWidth = const(3.dp),
        onClick = select,
    )
    SymbolLayer(
        id = "real-person",
        source = realSource,
        iconImage = personIcon,
        iconColor = const(colors.onPrimary),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    // Mocked location: always visible while mocking, even when the pin is cleared.
    val mockedSource = pointsSource(listOfNotNull(mocked), PinKind.Mocked)
    CircleLayer(
        id = "mocked-base",
        source = mockedSource,
        radius = const(5.dp),
        color = const(colors.tertiary),
        strokeColor = const(colors.surface),
        strokeWidth = const(2.dp),
    )
    PinLayer("mocked", mockedSource, pinIcon, colors.tertiary, colors.surface, select)

    // Dropped pin on top, unless it is the location already being mocked.
    val dropped = pin?.takeUnless { mocked != null && it.sameAs(mocked) }
    PinLayer("pin", pointsSource(listOfNotNull(dropped), PinKind.Dropped), pinIcon, colors.primary, colors.surface, select)
}

/**
 * Two staggered rings that grow from nothing under the marker and fade out, so the loop never
 * visibly restarts. Its own composable so the per-frame animation only recomposes these layers.
 */
@Composable
@MaplibreComposable
private fun PulseLayer(at: LatLng?, color: Color) {
    val progress by rememberInfiniteTransition(label = "pulse")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(PULSE_MILLIS, easing = LinearEasing), RepeatMode.Restart), label = "pulse")
    val source = pointsSource(listOfNotNull(at), PinKind.Real)
    PulseRing("pulse-a", source, color, progress)
    PulseRing("pulse-b", source, color, (progress + 0.5f) % 1f)
}

private const val PULSE_MILLIS = 3600

@Composable
@MaplibreComposable
private fun PulseRing(id: String, source: GeoJsonSource, color: Color, t: Float) {
    val grow = 1f - (1f - t) * (1f - t) * (1f - t) // ease-out cubic: fast start, gentle finish
    val fade = (1f - t) * (1f - t)
    CircleLayer(
        id = id,
        source = source,
        radius = const((44 * grow).dp),
        radiusTransition = NoTransition,
        color = const(color),
        opacity = const(0.35f * fade),
        opacityTransition = NoTransition,
        strokeColor = const(color),
        strokeWidth = const(1.5.dp),
        strokeOpacity = const(0.6f * fade),
        strokeOpacityTransition = NoTransition,
    )
}

@Composable
@MaplibreComposable
private fun pointsSource(points: List<LatLng>, kind: PinKind): GeoJsonSource =
    rememberGeoJsonSource(GeoJsonData.JsonString(pointsJson(points, kind)))

@Composable
@MaplibreComposable
private fun PinLayer(
    id: String,
    source: GeoJsonSource,
    icon: Expression<ImageValue>,
    color: Color,
    outline: Color,
    onClick: FeaturesClickHandler,
) {
    SymbolLayer(
        id = id,
        source = source,
        iconImage = icon,
        iconColor = const(color),
        iconHaloColor = const(outline),
        iconHaloWidth = const(1.5.dp),
        iconAnchor = const(SymbolAnchor.Bottom),
        // The SDF bitmap adds 6dp of padding and the glyph's tip sits 4dp above its bottom edge.
        iconOffset = const(DpOffset(0.dp, 10.dp)),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
        onClick = onClick,
    )
}

private fun pointsJson(points: List<LatLng>, kind: PinKind): String =
    points.joinToString(prefix = """{"type":"FeatureCollection","features":[""", postfix = "]}") {
        """{"type":"Feature","geometry":{"type":"Point","coordinates":[${it.lng},${it.lat}]},""" +
            """"properties":{"lat":${it.lat},"lng":${it.lng},"kind":"${kind.name}"}}"""
    }

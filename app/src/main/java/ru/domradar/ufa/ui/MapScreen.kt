package ru.domradar.ufa.ui

import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import ru.domradar.ufa.data.Complex
import ru.domradar.ufa.data.isSoon

/** Бесплатная векторная карта OpenStreetMap (OpenFreeMap) — без ключей и лимитов, светлый минималистичный стиль. */
private const val MAP_STYLE = "https://tiles.openfreemap.org/styles/positron"
private const val SRC = "jk"
private const val CLUSTERS = "jk-clusters"
private const val COUNTS = "jk-counts"
private const val DOTS = "jk-dots"
private const val NAMES = "jk-names"
private const val FONT = "Noto Sans Regular"
private val UFA = LatLng(54.745, 55.985)

/**
 * Карта Уфы со всеми ЖК из списка. Близкие точки объединяются в кружок с числом (нажатие — приблизить),
 * у каждой отдельной точки подписано название, подписи не налезают друг на друга.
 * Нажатие на точку — карточка внизу, нажатие на карточку — страница ЖК. Масштаб — двумя пальцами или кнопками.
 */
@Composable
fun MapScreen(items: List<Complex>, onOpen: (Complex) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var pickedId by rememberSaveable { mutableStateOf<String?>(null) }
    val picked = items.firstOrNull { it.id == pickedId }
    val current by rememberUpdatedState(items)
    var style by remember { mutableStateOf<Style?>(null) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val ink = MaterialTheme.colorScheme.onSurface.toArgb()

    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            map = m
            m.cameraPosition = CameraPosition.Builder().target(UFA).zoom(10.6).build()
            m.setMinZoomPreference(9.0)
            m.setMaxZoomPreference(18.0)
            m.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isZoomGesturesEnabled = true // щипок двумя пальцами и двойное касание
                isScrollGesturesEnabled = true
            }
            m.setStyle(Style.Builder().fromUri(MAP_STYLE)) { st ->
                russianLabels(st)
                addJkLayers(st, current, ink)
                style = st
            }
            m.addOnMapClickListener { p ->
                val pt = m.projection.toScreenLocation(p)
                val r = 30f
                val box = RectF(pt.x - r, pt.y - r, pt.x + r, pt.y + r)
                val cluster = m.queryRenderedFeatures(box, CLUSTERS).firstOrNull()
                if (cluster != null) {
                    // Кружок с числом — приближаем, пока точки не разойдутся.
                    val src = m.style?.getSourceAs<GeoJsonSource>(SRC)
                    val zoom = src?.getClusterExpansionZoom(cluster)?.toDouble() ?: (m.cameraPosition.zoom + 2)
                    val c = cluster.geometry() as Point
                    m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(c.latitude(), c.longitude()), zoom + 0.3), 450)
                    pickedId = null
                } else {
                    pickedId = m.queryRenderedFeatures(box, DOTS, NAMES).firstOrNull()?.getStringProperty("id")
                }
                true
            }
        }
    }
    // Список поменялся (фильтр, поиск, обновление) — обновляем точки.
    LaunchedEffect(items, style) {
        style?.getSourceAs<GeoJsonSource>(SRC)?.setGeoJson(features(items))
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

        val onMap = items.count { it.lat != null }
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            shadowElevation = 3.dp,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 10.dp),
        ) {
            Text(
                if (onMap == items.size) "$onMap ЖК на карте" else "$onMap из ${items.size} ЖК на карте",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // Кнопки масштаба (плюс к щипку двумя пальцами).
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ZoomButton(Icons.Default.Add, "Приблизить") { map?.animateCamera(CameraUpdateFactory.zoomIn(), 250) }
            ZoomButton(Icons.Default.Remove, "Отдалить") { map?.animateCamera(CameraUpdateFactory.zoomOut(), 250) }
        }

        AnimatedVisibility(
            visible = picked != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
        ) {
            picked?.let { ComplexCard(it, onClick = { onOpen(it) }) }
        }
    }
}

@Composable
private fun ZoomButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        shadowElevation = 3.dp,
        modifier = Modifier.size(46.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, label) }
    }
}

/** Подписи городской карты — по-русски (в стиле по умолчанию они двуязычные). */
private fun russianLabels(st: Style) {
    val ru = Expression.coalesce(Expression.get("name:ru"), Expression.get("name"))
    st.layers.filterIsInstance<SymbolLayer>()
        .filter { l -> listOf("place", "water", "label", "name", "poi").any { it in l.id } && "housenumber" !in l.id && "shield" !in l.id }
        .forEach { it.setProperties(PropertyFactory.textField(ru)) }
}

private fun addJkLayers(st: Style, items: List<Complex>, ink: Int) {
    val isCluster = Expression.has("point_count")
    st.addSource(
        GeoJsonSource(
            SRC,
            features(items),
            GeoJsonOptions().withCluster(true).withClusterRadius(42).withClusterMaxZoom(14),
        )
    )
    // Кружки-группы с числом ЖК.
    st.addLayer(
        CircleLayer(CLUSTERS, SRC).withFilter(isCluster).withProperties(
            PropertyFactory.circleColor(MapBuilt.toArgb()),
            PropertyFactory.circleRadius(
                Expression.step(Expression.get("point_count"), Expression.literal(16f), Expression.stop(5, 20f), Expression.stop(10, 24f))
            ),
            PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),
            PropertyFactory.circleStrokeWidth(3f),
            PropertyFactory.circleOpacity(0.92f),
        )
    )
    st.addLayer(
        SymbolLayer(COUNTS, SRC).withFilter(isCluster).withProperties(
            PropertyFactory.textField(Expression.toString(Expression.get("point_count"))),
            PropertyFactory.textFont(arrayOf(FONT)),
            PropertyFactory.textSize(14f),
            PropertyFactory.textColor(android.graphics.Color.WHITE),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true),
        )
    )
    // Отдельные ЖК: точка + название рядом (место подписи выбирается так, чтобы не налезать на соседей).
    st.addLayer(
        CircleLayer(DOTS, SRC).withFilter(Expression.not(isCluster)).withProperties(
            PropertyFactory.circleRadius(8f),
            PropertyFactory.circleColor(
                Expression.match(
                    Expression.get("kind"),
                    Expression.color(MapBuilt.toArgb()),
                    Expression.stop("soon", Expression.color(MapSoon.toArgb())),
                )
            ),
            PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),
            PropertyFactory.circleStrokeWidth(2.5f),
        )
    )
    st.addLayer(
        SymbolLayer(NAMES, SRC).withFilter(Expression.not(isCluster)).withProperties(
            PropertyFactory.textField(Expression.get("name")),
            PropertyFactory.textFont(arrayOf(FONT)),
            PropertyFactory.textSize(13f),
            PropertyFactory.textColor(ink),
            PropertyFactory.textHaloColor(android.graphics.Color.WHITE),
            PropertyFactory.textHaloWidth(2f),
            PropertyFactory.textVariableAnchor(arrayOf("top", "bottom", "right", "left", "top-right", "top-left", "bottom-right", "bottom-left")),
            PropertyFactory.textRadialOffset(1.1f),
            PropertyFactory.textJustify("auto"),
            PropertyFactory.textMaxWidth(8f),
            PropertyFactory.textPadding(3f),
            PropertyFactory.textAllowOverlap(false),
        )
    )
}

private fun features(items: List<Complex>): FeatureCollection = FeatureCollection.fromFeatures(
    items.filter { it.lat != null && it.lon != null }.map { c ->
        Feature.fromGeometry(Point.fromLngLat(c.lon!!, c.lat!!)).apply {
            addStringProperty("id", c.id)
            addStringProperty("name", c.name)
            addStringProperty("kind", if (c.isSoon()) "soon" else "built")
        }
    }
)

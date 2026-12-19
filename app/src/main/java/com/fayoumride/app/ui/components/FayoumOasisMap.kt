package com.fayoumride.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fayoumride.app.data.DriverProfileFs
import com.fayoumride.app.data.FayoumCatalog
import com.fayoumride.app.data.FayoumPlace
import com.fayoumride.app.ui.MapPinMode
import com.fayoumride.app.ui.theme.ApproveGreen
import com.fayoumride.app.ui.theme.DesertAmber
import com.fayoumride.app.ui.theme.LakeBlue
import com.fayoumride.app.ui.theme.OasisTeal

private const val MIN_LAT = 29.13
private const val MAX_LAT = 29.53
private const val MIN_LNG = 30.33
private const val MAX_LNG = 31.02

@Composable
fun FayoumOasisMap(
    pickup: FayoumPlace,
    destination: FayoumPlace,
    onlineDrivers: List<DriverProfileFs>,
    mapPinMode: MapPinMode,
    isArabic: Boolean,
    onModeChange: (MapPinMode) -> Unit,
    onMapTap: (Double, Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Mode selector bar (tap Pickup or Destination mode)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MapModeChip(
                            selected = mapPinMode == MapPinMode.PICKUP,
                            color = OasisTeal,
                            icon = Icons.Rounded.MyLocation,
                            label = if (isArabic) "تحديد الانطلاق" else "Set Pickup",
                            onClick = { onModeChange(MapPinMode.PICKUP) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("map_mode_pickup")
                        )
                        MapModeChip(
                            selected = mapPinMode == MapPinMode.DESTINATION,
                            color = DesertAmber,
                            icon = Icons.Rounded.LocationOn,
                            label = if (isArabic) "تحديد الوصول" else "Set Dropoff",
                            onClick = { onModeChange(MapPinMode.DESTINATION) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("map_mode_destination")
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (mapPinMode == MapPinMode.PICKUP) OasisTeal else DesertAmber
                        )
                        Text(
                            text = when {
                                mapPinMode == MapPinMode.PICKUP && isArabic ->
                                    "اضغط في أي مكان على الخريطة لتحديد نقطة الانطلاق"
                                mapPinMode == MapPinMode.DESTINATION && isArabic ->
                                    "اضغط في أي مكان على الخريطة لتحديد مكان الوصول"
                                mapPinMode == MapPinMode.PICKUP ->
                                    "Tap anywhere on the map to place your Pickup pin"
                                else ->
                                    "Tap anywhere on the map to place your Destination pin"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Interactive Al-Fayoum Map Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFE7F4F0),
                                Color(0xFFF6F1E4)
                            )
                        )
                    )
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(mapPinMode) {
                        detectTapGestures { offset ->
                            if (canvasSize.width > 0 && canvasSize.height > 0) {
                                val w = canvasSize.width.toFloat()
                                val h = canvasSize.height.toFloat()
                                val padX = w * 0.08f
                                val padY = h * 0.12f
                                val mapW = (w - padX * 2).coerceAtLeast(1f)
                                val mapH = (h - padY * 2).coerceAtLeast(1f)

                                val xNorm = ((offset.x - padX) / mapW).coerceIn(0f, 1f)
                                val yNorm = ((offset.y - padY) / mapH).coerceIn(0f, 1f)

                                val tappedLng = MIN_LNG + xNorm * (MAX_LNG - MIN_LNG)
                                val tappedLat = MIN_LAT + (1f - yNorm) * (MAX_LAT - MIN_LAT)
                                onMapTap(tappedLat, tappedLng)
                            }
                        }
                    }
                    .testTag("fayoum_interactive_map")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val padX = size.width * 0.08f
                    val padY = size.height * 0.12f
                    val mapW = size.width - padX * 2
                    val mapH = size.height - padY * 2

                    fun project(lat: Double, lng: Double): Offset {
                        val xNorm = ((lng - MIN_LNG) / (MAX_LNG - MIN_LNG)).toFloat().coerceIn(0f, 1f)
                        val yNorm = (1f - ((lat - MIN_LAT) / (MAX_LAT - MIN_LAT)).toFloat()).coerceIn(0f, 1f)
                        return Offset(padX + xNorm * mapW, padY + yNorm * mapH)
                    }

                    // Coordinate grid
                    val gridSteps = 6
                    for (i in 1 until gridSteps) {
                        val x = size.width * (i.toFloat() / gridSteps)
                        val y = size.height * (i.toFloat() / gridSteps)
                        drawLine(outlineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        drawLine(outlineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }

                    // Green oasis agricultural basin around Fayoum center
                    val centerFayoum = project(29.32, 30.85)
                    drawOval(
                        color = ApproveGreen.copy(alpha = 0.08f),
                        topLeft = Offset(centerFayoum.x - size.width * 0.25f, centerFayoum.y - size.height * 0.30f),
                        size = Size(size.width * 0.50f, size.height * 0.60f)
                    )

                    // Main Al-Fayoum road corridors
                    val roadColor = Color(0xFFB0BEC5).copy(alpha = 0.65f)
                    val pStation = project(29.3084, 30.8418)
                    val pSinnuris = project(29.4134, 30.8664)
                    val pTamiya = project(29.4833, 30.9667)
                    val pItsa = project(29.2333, 30.8500)
                    val pQarun = project(29.4700, 30.6000)
                    val pTunis = project(29.4678, 30.5844)
                    val pRayan = project(29.1800, 30.3800)

                    drawLine(roadColor, pStation, pSinnuris, strokeWidth = 4f)
                    drawLine(roadColor, pSinnuris, pTamiya, strokeWidth = 4f)
                    drawLine(roadColor, pStation, pItsa, strokeWidth = 4f)
                    drawLine(roadColor, pStation, pQarun, strokeWidth = 3.5f)
                    drawLine(roadColor, pQarun, pTunis, strokeWidth = 3.5f)
                    drawLine(roadColor, pTunis, pRayan, strokeWidth = 3f)

                    // Lake Qarun stylized shape
                    val lakeCenter = project(29.475, 30.585)
                    drawOval(
                        color = LakeBlue.copy(alpha = 0.28f),
                        topLeft = Offset(lakeCenter.x - 62f, lakeCenter.y - 18f),
                        size = Size(124f, 36f)
                    )

                    // Wadi El Rayan stylized lakes
                    drawCircle(
                        color = LakeBlue.copy(alpha = 0.26f),
                        radius = 22f,
                        center = pRayan
                    )

                    // Reference landmark dots
                    FayoumCatalog.PLACES.forEach { place ->
                        val pos = project(place.lat, place.lng)
                        drawCircle(
                            color = OasisTeal.copy(alpha = 0.30f),
                            radius = 7.5f,
                            center = pos
                        )
                        drawCircle(
                            color = surfaceColor,
                            radius = 3.5f,
                            center = pos
                        )
                    }

                    // Curved route arc from pickup to destination
                    val pStart = project(pickup.lat, pickup.lng)
                    val pEnd = project(destination.lat, destination.lng)
                    val midX = (pStart.x + pEnd.x) / 2f
                    val midY = minOf(pStart.y, pEnd.y) - 40f
                    val routePath = Path().apply {
                        moveTo(pStart.x, pStart.y)
                        quadraticTo(midX, midY, pEnd.x, pEnd.y)
                    }
                    drawPath(
                        path = routePath,
                        color = OasisTeal,
                        style = Stroke(
                            width = 6f,
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                        )
                    )

                    // Online drivers markers
                    onlineDrivers.forEach { driver ->
                        val dPos = project(driver.lat, driver.lng)
                        drawCircle(
                            color = ApproveGreen.copy(alpha = 0.25f),
                            radius = 16f,
                            center = dPos
                        )
                        drawCircle(
                            color = ApproveGreen,
                            radius = 7f,
                            center = dPos
                        )
                    }

                    // Pickup pin (Teal)
                    drawCircle(color = OasisTeal.copy(alpha = 0.28f), radius = 20f, center = pStart)
                    drawCircle(color = OasisTeal, radius = 10f, center = pStart)
                    drawCircle(color = Color.White, radius = 4.5f, center = pStart)

                    // Destination pin (Amber)
                    drawCircle(color = DesertAmber.copy(alpha = 0.28f), radius = 20f, center = pEnd)
                    drawCircle(color = DesertAmber, radius = 10f, center = pEnd)
                    drawCircle(color = Color.White, radius = 4.5f, center = pEnd)
                }

                // Legend chip overlay
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LegendDot(color = OasisTeal, label = if (isArabic) "انطلاق" else "Pickup")
                        LegendDot(color = DesertAmber, label = if (isArabic) "وصول" else "Dropoff")
                        LegendDot(color = ApproveGreen, label = if (isArabic) "سواق" else "Driver")
                    }
                }

                // Route endpoint labels at bottom
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isArabic) pickup.nameAr else pickup.nameEn,
                            style = MaterialTheme.typography.labelLarge,
                            color = OasisTeal,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = " → ",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (isArabic) destination.nameAr else destination.nameEn,
                            style = MaterialTheme.typography.labelLarge,
                            color = DesertAmber,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapModeChip(
    selected: Boolean,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(42.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) color else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

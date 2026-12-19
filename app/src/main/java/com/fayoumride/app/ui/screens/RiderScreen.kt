package com.fayoumride.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fayoumride.app.data.DriverProfileFs
import com.fayoumride.app.data.FayoumCatalog
import com.fayoumride.app.data.FayoumPlace
import com.fayoumride.app.data.LocationHelper
import com.fayoumride.app.data.RideFs
import com.fayoumride.app.data.VehicleTier
import com.fayoumride.app.ui.FayoumUiState
import com.fayoumride.app.ui.MapPinMode
import com.fayoumride.app.ui.UiStrings
import com.fayoumride.app.ui.components.FayoumOasisMap
import com.fayoumride.app.ui.screens.SupportTicketCard
import com.fayoumride.app.ui.theme.ApproveGreen
import com.fayoumride.app.ui.theme.DesertAmber
import com.fayoumride.app.ui.theme.OasisTeal
import kotlinx.coroutines.launch

@Composable
fun RiderScreen(
    state: FayoumUiState,
    strings: UiStrings,
    rides: List<RideFs>,
    onlineDrivers: List<DriverProfileFs>,
    onMapModeChange: (MapPinMode) -> Unit,
    onMapTap: (Double, Double) -> Unit,
    onGpsLoadingChange: (Boolean) -> Unit,
    onGpsLocationSuccess: (Double, Double) -> Unit,
    onGpsLocationError: (Boolean) -> Unit,
    onPickupNameChange: (String) -> Unit,
    onDestinationNameChange: (String) -> Unit,
    onSelectPickup: (FayoumPlace) -> Unit,
    onSelectDestination: (FayoumPlace) -> Unit,
    onSwapPlaces: () -> Unit,
    onSelectVehicle: (VehicleTier) -> Unit,
    onRequestRide: () -> Unit,
    onCancelRide: (String) -> Unit,
    onRateRide: (String, Int) -> Unit,
    supportFeedback: String?,
    isSupportSending: Boolean,
    onSubmitSupportTicket: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun fetchRiderGps() {
        scope.launch {
            onGpsLoadingChange(true)
            LocationHelper.fetchCurrentGpsLocation(context)
                .onSuccess { (lat, lng) -> onGpsLocationSuccess(lat, lng) }
                .onFailure { onGpsLocationError(false) }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.any { it }
        if (granted) {
            fetchRiderGps()
        } else {
            onGpsLocationError(true)
        }
    }

    val activeRide = rides.firstOrNull {
        it.status in listOf("searching", "accepted", "arrived", "started")
    }
    val unratedCompletedRide = rides.firstOrNull {
        it.status == "completed" && it.rating == null
    }
    val pastRides = rides.filter { it.status == "completed" || it.status == "cancelled" }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (state.isArabic) "خطط لمشوارك" else "Plan your ride",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (state.isArabic) "اختار هتركب منين ورايح فين، وشوف السعر قبل ما تطلب." else "Choose your pickup and destination, then check the fare before booking.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Online driver availability pill
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${strings.onlineDriversNearby}: ${onlineDrivers.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = OasisTeal
                            )
                            Text(
                                text = "${state.currentQuote.km} ${strings.km} • ~${state.currentQuote.durationMin} ${strings.min}" +
                                if (state.currentQuote.isRoadRoute) {
                                    if (state.isArabic) " • مسار طريق" else " • road route"
                                } else {
                                    if (state.isArabic) " • تقدير تقريبي" else " • approx."
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = OasisTeal
                            )
                        }
                    }
                }
            }

            // Active Ride Status Card
            if (activeRide != null) {
                item {
                    ActiveRiderTripCard(
                        ride = activeRide,
                        isArabic = state.isArabic,
                        strings = strings,
                        onCancel = { onCancelRide(activeRide.id) }
                    )
                }
            }

            // Route Picker + GPS + Fare Quote + Request CTA
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (LocationHelper.hasLocationPermission(context)) {
                                    fetchRiderGps()
                                } else {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            },
                            enabled = !state.isRiderGpsLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("use_my_gps_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (state.isRiderGpsLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.GpsFixed,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = OasisTeal
                                )
                            }
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(strings.useMyGps)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FlexibleLocationField(
                                    label = strings.pickupLabel,
                                    place = state.pickupPlace,
                                    isArabic = state.isArabic,
                                    isPickup = true,
                                    isActiveMapMode = state.mapPinMode == MapPinMode.PICKUP,
                                    onNameChange = onPickupNameChange,
                                    onActivateMapMode = { onMapModeChange(MapPinMode.PICKUP) },
                                    onSelectQuickPlace = onSelectPickup,
                                    testTag = "pickup_selector"
                                )
                                FlexibleLocationField(
                                    label = strings.destinationLabel,
                                    place = state.destinationPlace,
                                    isArabic = state.isArabic,
                                    isPickup = false,
                                    isActiveMapMode = state.mapPinMode == MapPinMode.DESTINATION,
                                    onNameChange = onDestinationNameChange,
                                    onActivateMapMode = { onMapModeChange(MapPinMode.DESTINATION) },
                                    onSelectQuickPlace = onSelectDestination,
                                    testTag = "destination_selector"
                                )
                            }
                            IconButton(
                                onClick = onSwapPlaces,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("swap_places_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapVert,
                                    contentDescription = "Swap pickup and destination",
                                    tint = OasisTeal
                                )
                            }
                        }

                        Text(
                            text = strings.selectVehicle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.currentQuote.options.chunked(2).forEach { rowOptions ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowOptions.forEach { quoteOption ->
                                        val selected = state.selectedVehicle == quoteOption.tier
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { onSelectVehicle(quoteOption.tier) }
                                                .testTag("vehicle_option_${quoteOption.tier.key}"),
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                            },
                                            border = BorderStroke(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = if (selected) OasisTeal else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = when (quoteOption.tier) {
                                                        VehicleTier.MOTORCYCLE -> Icons.Rounded.TwoWheeler
                                                        VehicleTier.TAXI -> Icons.Rounded.LocalTaxi
                                                        else -> Icons.Rounded.DirectionsCar
                                                    },
                                                    contentDescription = null,
                                                    tint = if (selected) OasisTeal else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = if (state.isArabic) quoteOption.tier.labelAr else quoteOption.tier.labelEn,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                                if (quoteOption.tier == VehicleTier.TAXI) {
                                                    Text(
                                                        text = if (state.isArabic) "بشروط صارمة" else "Strict Quality",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = DesertAmber,
                                                        maxLines = 1
                                                    )
                                                }
                                                Text(
                                                    text = "${quoteOption.priceEgp} ${strings.egp}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (selected) OasisTeal else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (state.riderFeedback != null) {
                            Text(
                                text = state.riderFeedback,
                                style = MaterialTheme.typography.bodyMedium,
                                color = OasisTeal
                            )
                        }

                        Button(
                            onClick = onRequestRide,
                            enabled = activeRide == null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("request_ride_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            val selectedPrice = state.currentQuote.options
                                .firstOrNull { it.tier == state.selectedVehicle }?.priceEgp ?: 0
                            Text("${strings.requestRide} • $selectedPrice ${strings.egp}")
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (state.isArabic) "اختار مكانك على الخريطة (اختياري)" else "Choose a point on the map (optional)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    FayoumOasisMap(
                        pickup = state.pickupPlace,
                        destination = state.destinationPlace,
                        onlineDrivers = onlineDrivers,
                        mapPinMode = state.mapPinMode,
                        isArabic = state.isArabic,
                        onModeChange = onMapModeChange,
                        onMapTap = onMapTap
                    )
                }
            }

            // Rating appears after the booking controls so it cannot cover the trip planner.
            if (unratedCompletedRide != null) {
                item {
                    RateRideCard(
                        ride = unratedCompletedRide,
                        strings = strings,
                        onSubmitRating = { stars -> onRateRide(unratedCompletedRide.id, stars) }
                    )
                }
            }

            // Trip History Section
            item {
                Text(
                    text = strings.rideHistoryTitle,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (pastRides.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.noRidesYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(pastRides, key = { it.id }) { ride ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ride.fromName} → ${ride.toName}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                val tier = VehicleTier.fromKey(ride.vehicle)
                                Text(
                                    text = "${if (state.isArabic) tier.labelAr else tier.labelEn} • ${ride.status.uppercase()}" +
                                        (ride.rating?.let { " • ★$it" } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${ride.price.toInt()} ${strings.egp}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = OasisTeal
                            )
                        }
                    }
                }
            }

            item {
                ColloquialDictionaryCard(isArabic = state.isArabic)
            }

            item {
                SupportTicketCard(
                    isArabic = state.isArabic,
                    feedback = supportFeedback,
                    isSending = isSupportSending,
                    onSubmit = onSubmitSupportTicket
                )
            }
        }
    }
}

@Composable
private fun FlexibleLocationField(
    label: String,
    place: FayoumPlace,
    isArabic: Boolean,
    isPickup: Boolean,
    isActiveMapMode: Boolean,
    onNameChange: (String) -> Unit,
    onActivateMapMode: () -> Unit,
    onSelectQuickPlace: (FayoumPlace) -> Unit,
    testTag: String
) {
    var expanded by remember { mutableStateOf(false) }
    val accent = if (isPickup) OasisTeal else DesertAmber

    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = if (isArabic) place.nameAr else place.nameEn,
            onValueChange = onNameChange,
            label = { Text(label) },
            singleLine = true,
            leadingIcon = {
                IconButton(onClick = onActivateMapMode) {
                    Icon(
                        imageVector = if (isPickup) Icons.Rounded.MyLocation else Icons.Rounded.LocationOn,
                        contentDescription = label,
                        tint = if (isActiveMapMode) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            trailingIcon = {
                IconButton(onClick = { expanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Map,
                        contentDescription = if (isArabic) "أماكن مشهورة" else "Quick landmarks",
                        tint = accent
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            FayoumCatalog.PLACES.forEach { preset ->
                DropdownMenuItem(
                    text = {
                        Text(if (isArabic) preset.nameAr else "${preset.nameEn} — ${preset.nameAr}")
                    },
                    onClick = {
                        onSelectQuickPlace(preset)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ActiveRiderTripCard(
    ride: RideFs,
    isArabic: Boolean,
    strings: UiStrings,
    onCancel: () -> Unit
) {
    val progress = when (ride.status) {
        "searching" -> 0.25f
        "accepted" -> 0.50f
        "arrived" -> 0.75f
        "started" -> 0.90f
        else -> 1f
    }
    val driverInfo = ride.driverName?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
    val statusText = when (ride.status) {
        "searching" -> if (isArabic) "بندور على أقرب سواق ليك..." else "Searching for nearby approved drivers..."
        "accepted" -> if (isArabic) "السواق$driverInfo قبل المشوار وفي طريقه ليك" else "Driver$driverInfo accepted and is heading to pickup"
        "arrived" -> if (isArabic) "السواق$driverInfo وصل مستنيك عند نقطة الركوب" else "Driver$driverInfo has arrived at pickup"
        "started" -> if (isArabic) "المشوار شغّال دلوقتي مع$driverInfo" else "Trip in progress with$driverInfo"
        else -> ride.status
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Verified, contentDescription = null, tint = OasisTeal)
                    Text(
                        text = strings.activeRideTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${ride.price.toInt()} ${strings.egp}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = OasisTeal
                )
            }
            Text(
                text = "${ride.fromName} → ${ride.toName}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = ApproveGreen
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium
            )
            if (ride.status in listOf("searching", "accepted", "arrived")) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.cancelRide)
                }
            }
        }
    }
}

@Composable
private fun RateRideCard(
    ride: RideFs,
    strings: UiStrings,
    onSubmitRating: (Int) -> Unit
) {
    var selectedStars by remember { mutableIntStateOf(5) }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "${strings.rateRideTitle}: ${ride.fromName} → ${ride.toName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                (1..5).forEach { star ->
                    IconButton(onClick = { selectedStars = star }) {
                        Icon(
                            imageVector = if (star <= selectedStars) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = "Rate $star stars",
                            tint = DesertAmber,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
            Button(
                onClick = { onSubmitRating(selectedStars) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("submit_rating_button")
            ) {
                Text(strings.submitRating)
            }
        }
    }
}

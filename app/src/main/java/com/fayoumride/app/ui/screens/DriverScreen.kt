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
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import android.net.Uri
import com.fayoumride.app.data.DriverDocumentsFs
import com.fayoumride.app.data.DriverProfileFs
import com.fayoumride.app.data.DriverLocationService
import com.fayoumride.app.data.FayoumCatalog
import com.fayoumride.app.data.FayoumPlace
import com.fayoumride.app.data.LocationHelper
import com.fayoumride.app.data.RideFs
import com.fayoumride.app.data.VehicleTier
import com.fayoumride.app.ui.FayoumUiState
import com.fayoumride.app.ui.UiStrings
import com.fayoumride.app.ui.theme.ApproveGreen
import com.fayoumride.app.ui.theme.ApproveGreenContainer
import com.fayoumride.app.ui.theme.DesertAmber
import com.fayoumride.app.ui.theme.DesertAmberContainer
import com.fayoumride.app.ui.theme.OasisTeal
import com.fayoumride.app.ui.theme.RejectRed
import com.fayoumride.app.ui.theme.RejectRedContainer
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun DriverScreen(
    state: FayoumUiState,
    strings: UiStrings,
    driverProfile: DriverProfileFs?,
    searchingRides: List<RideFs>,
    driverRides: List<RideFs>,
    onLicenseNameChange: (String) -> Unit,
    onDriverLicenseChange: (String) -> Unit,
    onVehicleLicenseChange: (String) -> Unit,
    onVehicleModelChange: (String) -> Unit,
    onVehicleColorChange: (String) -> Unit,
    onPlateChange: (String) -> Unit,
    onVehicleConditionChange: (String) -> Unit,
    onVehicleTypeChange: (VehicleTier) -> Unit,
    onTaxiTermsAcceptedChange: (Boolean) -> Unit,
    onCharterAcceptedChange: (Boolean) -> Unit,
    onSubmitVehicle: () -> Unit,
    onToggleOnline: (Boolean) -> Unit,
    onSelectHub: (FayoumPlace) -> Unit,
    onGpsLoadingChange: (Boolean) -> Unit,
    onGpsLocationSuccess: (Double, Double) -> Unit,
    onGpsLocationError: (Boolean) -> Unit,
    onAcceptRide: (String) -> Unit,
    onMarkArrived: (String) -> Unit,
    onStartRide: (String) -> Unit,
    onCompleteRide: (String) -> Unit,
    onCancelRide: (String) -> Unit,
    supportFeedback: String?,
    isSupportSending: Boolean,
    onSubmitSupportTicket: (String, String) -> Unit,
    driverDocuments: DriverDocumentsFs? = null,
    onUploadDocument: (String, Uri) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shouldGoOnlineAfterPermission by remember { mutableStateOf(false) }
    var showLocationDisclosure by remember { mutableStateOf(false) }

    LaunchedEffect(driverProfile?.status, driverProfile?.online) {
        if (driverProfile?.status == "approved" && driverProfile.online) {
            DriverLocationService.start(context)
        } else {
            DriverLocationService.stop(context)
        }
    }

    fun fetchDriverGps() {
        scope.launch {
            onGpsLoadingChange(true)
            LocationHelper.fetchCurrentGpsLocation(context)
                .onSuccess { (lat, lng) -> onGpsLocationSuccess(lat, lng) }
                .onFailure { onGpsLocationError(false) }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.any { it }
        if (granted) {
            fetchDriverGps()
            if (shouldGoOnlineAfterPermission) {
                shouldGoOnlineAfterPermission = false
                onToggleOnline(true)
            }
        } else {
            shouldGoOnlineAfterPermission = false
            onGpsLocationError(true)
        }
    }

    val nearbySearchingRides = searchingRides.filter { ride ->
        val lat = driverProfile?.lat ?: state.driverHubPlace.lat
        val lng = driverProfile?.lng ?: state.driverHubPlace.lng
        FayoumCatalog.haversineKm(lat, lng, ride.fromLat, ride.fromLng) <=
            FayoumCatalog.DRIVER_DISPATCH_RADIUS_KM
    }

    val activeTrip = driverRides.firstOrNull {
        it.status in listOf("accepted", "arrived", "started")
    }
    val completedTrips = driverRides.filter { it.status == "completed" }
    val grossTotal = completedTrips.sumOf { it.price }
    val commissionTotal = completedTrips.sumOf { it.commission }
    val netTotal = grossTotal - commissionTotal

    val ratings = completedTrips.mapNotNull { it.rating }
    val avgRating = if (ratings.isNotEmpty()) ratings.average() else null

    val isApproved = driverProfile?.status == "approved"
    val isSuspended = driverProfile?.status == "suspended"

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        if (showLocationDisclosure) {
            AlertDialog(
                onDismissRequest = { showLocationDisclosure = false },
                title = {
                    Text(if (state.isArabic) "مشاركة موقعك أثناء الاتصال" else "Location sharing while online")
                },
                text = {
                    Text(
                        if (state.isArabic) {
                            "لما تشغّل أونلاين، مشوار الفيوم بيستخدم موقعك عشان يوصّلك بطلبات قريبة ويحدّث مكانك أثناء الرحلة، حتى لو التطبيق في الخلفية. هيظهر إشعار مستمر طول ما أنت أونلاين، وتقدر توقف مشاركة الموقع بإيقاف حالة أونلاين. استخدم الميزة وقت الشغل بس."
                        } else {
                            "When you go online, Fayoum Ride uses your location to match nearby requests and update your position during work, including while the app is in the background. An ongoing notification is shown while you are online. Turn off Online to stop sharing. Use this feature only while working."
                        }
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showLocationDisclosure = false
                            if (LocationHelper.hasLocationPermission(context)) {
                                fetchDriverGps()
                                onToggleOnline(true)
                            } else {
                                shouldGoOnlineAfterPermission = true
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        }
                    ) {
                        Text(if (state.isArabic) "موافق ومتابعة" else "Agree and continue")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLocationDisclosure = false }) {
                        Text(if (state.isArabic) "مش دلوقتي" else "Not now")
                    }
                }
            )
        }

        LazyColumn(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Driver Approval & Online Presence Card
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
                        if (!isApproved) {
                            Surface(
                                color = if (isSuspended) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isSuspended) Icons.Rounded.WarningAmber else Icons.Rounded.HourglassTop,
                                        contentDescription = null,
                                        tint = if (isSuspended) RejectRed else DesertAmber
                                    )
                                    Text(
                                        text = if (isSuspended) strings.suspendedBanner else strings.pendingApprovalBanner,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = ApproveGreen
                                    )
                                    Column {
                                        Text(
                                            text = if (driverProfile?.online == true) strings.youAreOnline else strings.goOnline,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${driverProfile?.vehicleModel} • ${driverProfile?.vehicleColor} • ${driverProfile?.plate}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (!driverProfile?.vehicleCondition.isNullOrBlank()) {
                                            Text(
                                                text = "${if (state.isArabic) "الحالة" else "Condition"}: ${driverProfile?.vehicleCondition}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = OasisTeal
                                            )
                                        }
                                    }
                                }
                                Switch(
                                    checked = driverProfile?.online == true,
                                    onCheckedChange = { enabled ->
                                        if (!enabled) {
                                            onToggleOnline(false)
                                        } else {
                                            showLocationDisclosure = true
                                        }
                                    },
                                    modifier = Modifier.testTag("driver_online_switch")
                                )
                            }

                            DriverHubSelector(
                                label = strings.driverLocationHub,
                                selected = state.driverHubPlace,
                                isArabic = state.isArabic,
                                onSelect = onSelectHub
                            )

                            OutlinedButton(
                                onClick = {
                                    if (LocationHelper.hasLocationPermission(context)) {
                                        fetchDriverGps()
                                    } else {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                },
                                enabled = !state.isDriverGpsLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("driver_gps_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (state.isDriverGpsLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        Icons.Rounded.GpsFixed,
                                        contentDescription = null,
                                        tint = OasisTeal,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(strings.updateGpsLocation)
                            }
                        }

                        if (state.driverFeedback != null) {
                            Text(
                                text = state.driverFeedback,
                                style = MaterialTheme.typography.bodyMedium,
                                color = OasisTeal
                            )
                        }
                    }
                }
            }

            // Live Driver Rating + Tier + Earnings Summary
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, tint = OasisTeal)
                                Text(
                                    text = strings.earningsTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Surface(
                                color = DesertAmberContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = DesertAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (avgRating != null) {
                                            val rounded = (avgRating * 10.0).roundToInt() / 10.0
                                            "$rounded (${ratings.size})"
                                        } else {
                                            if (state.isArabic) "جديد" else "New"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = DesertAmber
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MetricColumn(strings.grossEarnings, "${grossTotal.roundToInt()} ${strings.egp}")
                            MetricColumn(strings.platformCommission, "${commissionTotal.roundToInt()} ${strings.egp}")
                            MetricColumn(strings.netEarnings, "${netTotal.roundToInt()} ${strings.egp}")
                        }

                        // Automatic Tier / Warning Badge based on real ratings
                        val (tierBg, tierFg, tierText) = when {
                            avgRating != null && avgRating < 4.0 -> Triple(
                                RejectRedContainer,
                                RejectRed,
                                if (state.isArabic) {
                                    "تنبيه انضباط: تقييمك أقل من 4.0 — حسّن التعامل مع الركاب لتجنب الإيقاف"
                                } else {
                                    "Warning: Rating below 4.0 — improve rider courtesy to avoid suspension"
                                }
                            )
                            avgRating != null && avgRating >= 4.8 && completedTrips.size >= 5 -> Triple(
                                ApproveGreenContainer,
                                ApproveGreen,
                                if (state.isArabic) {
                                    "كابتن ذهبي: تقييم ${((avgRating * 10).roundToInt() / 10.0)} — مؤهل لمكافأة التميز وأولوية الطلبات"
                                } else {
                                    "Gold Captain: Eligible for weekly bonus & priority dispatch"
                                }
                            )
                            else -> Triple(
                                MaterialTheme.colorScheme.surface,
                                OasisTeal,
                                if (state.isArabic) {
                                    "كابتن ملتزم — حافظ على تقييم 4.8+ للوصول للمستوى الذهبي والمكافآت"
                                } else {
                                    "Good standing — maintain 4.8+ rating for Gold bonuses"
                                }
                            )
                        }
                        Surface(
                            color = tierBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tierText,
                                style = MaterialTheme.typography.bodySmall,
                                color = tierFg,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Rewards & Penalties Charter Card
            item {
                RewardsAndPenaltiesCard(isArabic = state.isArabic)
            }

            // Active Driver Trip
            if (activeTrip != null) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(2.dp, OasisTeal)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${strings.activeRideTitle} • ${activeTrip.riderName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = OasisTeal
                                )
                                Text(
                                    text = "${activeTrip.price.toInt()} ${strings.egp}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "${activeTrip.fromName} → ${activeTrip.toName}",
                                style = MaterialTheme.typography.bodyLarge
                            )

                            when (activeTrip.status) {
                                "accepted" -> Button(
                                    onClick = { onMarkArrived(activeTrip.id) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("mark_arrived_button")
                                ) {
                                    Text(strings.markArrived)
                                }
                                "arrived" -> Button(
                                    onClick = { onStartRide(activeTrip.id) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("start_ride_button")
                                ) {
                                    Text(strings.startRide)
                                }
                                "started" -> Button(
                                    onClick = { onCompleteRide(activeTrip.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ApproveGreen),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("complete_ride_button")
                                ) {
                                    Text(strings.completeRide)
                                }
                            }
                            if (activeTrip.status in listOf("accepted", "arrived")) {
                                OutlinedButton(
                                    onClick = { onCancelRide(activeTrip.id) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .testTag("driver_cancel_ride_button")
                                ) {
                                    Text(strings.cancelRide)
                                }
                            }
                        }
                    }
                }
            }

            // Incoming Searching Ride Offers
            item {
                Text(
                    text = strings.incomingRequests,
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (nearbySearchingRides.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.noIncomingRequests,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(nearbySearchingRides, key = { it.id }) { ride ->
                    val distToPickup = FayoumCatalog.haversineKm(
                        driverProfile?.lat ?: state.driverHubPlace.lat,
                        driverProfile?.lng ?: state.driverHubPlace.lng,
                        ride.fromLat,
                        ride.fromLng
                    )
                    val distRounded = (distToPickup * 10.0).roundToInt() / 10.0
                    val withinRange = distToPickup <= FayoumCatalog.DRIVER_DISPATCH_RADIUS_KM

                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${ride.fromName} → ${ride.toName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (ride.riderName.isNotBlank()) {
                                        Text(
                                            text = ride.riderName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = "${ride.price.toInt()} ${strings.egp}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = OasisTeal,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            val tier = VehicleTier.fromKey(ride.vehicle)
                            Text(
                                text = "${if (state.isArabic) tier.labelAr else tier.labelEn} • $distRounded ${strings.km}" +
                                    if (withinRange) " (≤ 6 ${strings.km})" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { onAcceptRide(ride.id) },
                                enabled = isApproved && driverProfile?.online == true &&
                                    activeTrip == null && withinRange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("accept_ride_button_${ride.id}")
                            ) {
                                Text(strings.acceptRide)
                            }
                        }
                    }
                }
            }

            // Vehicle Registration Form
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.LocalTaxi, contentDescription = null, tint = OasisTeal)
                            Text(
                                text = strings.driverRegTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedTextField(
                            value = state.licenseNameInput,
                            onValueChange = onLicenseNameChange,
                            label = { Text(strings.licenseName) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("license_name_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = state.driverLicenseInput,
                                onValueChange = onDriverLicenseChange,
                                label = { Text(strings.driverLicenseNumber) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("driver_license_input")
                            )
                            OutlinedTextField(
                                value = state.vehicleLicenseInput,
                                onValueChange = onVehicleLicenseChange,
                                label = { Text(strings.vehicleLicenseNumber) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vehicle_license_input")
                            )
                        }

                        OutlinedTextField(
                            value = state.vehicleModelInput,
                            onValueChange = onVehicleModelChange,
                            label = { Text(strings.vehicleModel) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vehicle_model_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = state.vehicleColorInput,
                                onValueChange = onVehicleColorChange,
                                label = { Text(strings.vehicleColor) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vehicle_color_input")
                            )
                            OutlinedTextField(
                                value = state.plateInput,
                                onValueChange = onPlateChange,
                                label = { Text(strings.plateNumber) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("plate_input")
                            )
                        }

                        OutlinedTextField(
                            value = state.vehicleConditionInput,
                            onValueChange = onVehicleConditionChange,
                            label = { Text(strings.vehicleCondition) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vehicle_condition_input")
                        )

                        val conditionPresets = if (state.isArabic) {
                            listOf("ممتازة", "جيدة جداً", "جيدة")
                        } else {
                            listOf("Excellent", "Very Good", "Good")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            conditionPresets.forEach { preset ->
                                FilterChip(
                                    selected = state.vehicleConditionInput == preset,
                                    onClick = { onVehicleConditionChange(preset) },
                                    label = { Text(preset, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // 2x2 grid for Motorcycle, Economy, Comfort, Strict Taxi
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            VehicleTier.entries.chunked(2).forEach { rowTiers ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowTiers.forEach { tier ->
                                        FilterChip(
                                            selected = state.driverVehicleTypeInput == tier,
                                            onClick = { onVehicleTypeChange(tier) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = when (tier) {
                                                        VehicleTier.MOTORCYCLE -> Icons.Rounded.TwoWheeler
                                                        VehicleTier.TAXI -> Icons.Rounded.LocalTaxi
                                                        else -> Icons.Rounded.DirectionsCar
                                                    },
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = if (state.isArabic) tier.labelAr else tier.labelEn,
                                                    maxLines = 1
                                                )
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        // Strict Taxi terms card + mandatory checkbox when TAXI is selected
                        if (state.driverVehicleTypeInput == VehicleTier.TAXI) {
                            Surface(
                                color = DesertAmberContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (state.isArabic) {
                                            "شروط التاكسي الصارمة في مشوار الفيوم:"
                                        } else {
                                            "Strict Taxi Compliance Rules:"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = DesertAmber
                                    )
                                    Text(
                                        text = if (state.isArabic) {
                                            "• رخصة تاكسي أجرة سارية وفحص فني ساري.\n• الالتزام التام بسعر التطبيق المحدد بدون فصال أو زيادة.\n• نظافة تامة وتكييف شغال وممنوع التدخين أثناء الرحلة.\n• أي شكوى أو مخالفة للسعر تعرض التاكسي للإيقاف الفوري."
                                        } else {
                                            "• Valid commercial taxi license & inspection.\n• Strict adherence to app fare (no haggling).\n• Clean A/C cabin & zero smoking.\n• Fare violations result in immediate suspension."
                                        },
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onTaxiTermsAcceptedChange(!state.taxiStrictTermsAccepted) }
                                    ) {
                                        Checkbox(
                                            checked = state.taxiStrictTermsAccepted,
                                            onCheckedChange = onTaxiTermsAcceptedChange,
                                            modifier = Modifier.testTag("taxi_terms_checkbox")
                                        )
                                        Text(
                                            text = if (state.isArabic) {
                                                "أتعهد بالالتزام بكل شروط التاكسي الصارمة"
                                            } else {
                                                "I accept all strict Taxi rules"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        // Driver Respect & Conduct Charter Checkbox
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onCharterAcceptedChange(!state.driverCharterAccepted) }
                        ) {
                            Checkbox(
                                checked = state.driverCharterAccepted,
                                onCheckedChange = onCharterAcceptedChange,
                                modifier = Modifier.testTag("driver_charter_checkbox")
                            )
                            Text(
                                text = if (state.isArabic) {
                                    "أوافق على ميثاق احترام العميل ولائحة المكافآت والعقوبات"
                                } else {
                                    "I agree to the Rider Respect Charter & Rewards/Penalties policy"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedButton(
                            onClick = onSubmitVehicle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("submit_vehicle_button")
                        ) {
                            Icon(Icons.Rounded.DirectionsCar, contentDescription = null)
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(strings.saveVehicle)
                        }
                    }
                }
            }

            item {
                DriverDocumentsCard(
                    isArabic = state.isArabic,
                    documents = driverDocuments,
                    onUploadDocument = onUploadDocument
                )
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
private fun RewardsAndPenaltiesCard(isArabic: Boolean) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = DesertAmber)
                Text(
                    text = if (isArabic) "لائحة المكافآت والعقوبات وميثاق الاحترام" else "Driver Rewards, Penalties & Respect Charter",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Surface(
                color = ApproveGreenContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isArabic) {
                        "المكافآت:\n• تقييم 4.8★ فأعلى: لقب كابتن ذهبي + أولوية في استقبال الطلبات + حافز أسبوعي وإعفاء جزئي من العمولة لأعلى 5 سواقين.\n• التزام كامل بالأدب ونظافة المركبة: ترقية وتثبيت في الفئات المميزة."
                    } else {
                        "Rewards:\n• 4.8★+ rating: Gold badge, priority ride dispatch, and weekly commission rebate for top 5 drivers."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ApproveGreen,
                    modifier = Modifier.padding(10.dp)
                )
            }
            Surface(
                color = RejectRedContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isArabic) {
                        "العقوبات:\n• سوء المعاملة أو عدم الالتزام بالسعر: إنذار رسمي أول، وإذا تكرر إيقاف 48 ساعة ثم فصل نهائي.\n• هبوط التقييم عن 4.0★: مراجعة وإيقاف مؤقت حتى استيفاء معايير الخدمة."
                    } else {
                        "Penalties:\n• Rudeness or overcharging: Formal warning, 48h suspension on repeat, then permanent ban.\n• Rating below 4.0★: Account review & temporary suspension."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = RejectRed,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun DriverHubSelector(
    label: String,
    selected: FayoumPlace,
    isArabic: Boolean,
    onSelect: (FayoumPlace) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.GpsFixed, contentDescription = null, tint = OasisTeal)
                Column {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = if (isArabic) selected.nameAr else "${selected.nameEn} (${selected.nameAr})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            FayoumCatalog.PLACES.forEach { place ->
                DropdownMenuItem(
                    text = { Text(if (isArabic) place.nameAr else "${place.nameEn} — ${place.nameAr}") },
                    onClick = {
                        onSelect(place)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = OasisTeal
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

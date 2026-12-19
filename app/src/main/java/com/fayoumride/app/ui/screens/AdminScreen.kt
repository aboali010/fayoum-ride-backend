package com.fayoumride.app.ui.screens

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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fayoumride.app.data.AdminStats
import com.fayoumride.app.data.CombinedDriverAdminRow
import com.fayoumride.app.data.SupportTicketFs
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
import kotlin.math.roundToInt

@Composable
fun AdminScreen(
    state: FayoumUiState,
    strings: UiStrings,
    drivers: List<CombinedDriverAdminRow>,
    stats: AdminStats,
    onSelectFilter: (String) -> Unit,
    onApproveDriver: (String) -> Unit,
    onSuspendDriver: (String) -> Unit,
    supportTickets: List<SupportTicketFs>,
    onResolveSupportTicket: (String) -> Unit,
    onReviewDocuments: (String, Boolean) -> Unit = { _, _ -> },
    onOpenDocument: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val filteredDrivers = when (state.adminFilterStatus) {
        "all" -> drivers
        else -> drivers.filter { it.driver.status == state.adminFilterStatus }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = strings.adminTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    color = OasisTeal,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AdminStatTile(
                        title = if (state.isArabic) "سواقين مستنيين الموافقة" else "Pending Drivers",
                        value = stats.pendingDrivers.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    AdminStatTile(
                        title = if (state.isArabic) "أونلاين دلوقتي" else "Online Drivers",
                        value = stats.onlineDrivers.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AdminStatTile(
                        title = if (state.isArabic) "مشاوير خلصت" else "Completed Rides",
                        value = "${stats.completedRides}/${stats.totalRides}",
                        modifier = Modifier.weight(1f)
                    )
                    AdminStatTile(
                        title = if (state.isArabic) "عمولة 5%" else "5% Commission",
                        value = "${stats.commissionRevenueEgp.roundToInt()} ${strings.egp}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                val filters = listOf(
                    "pending" to if (state.isArabic) "تحت المراجعة" else "Pending",
                    "approved" to if (state.isArabic) "معتمد" else "Approved",
                    "suspended" to if (state.isArabic) "موقوف" else "Suspended",
                    "all" to if (state.isArabic) "الكل" else "All"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filters.forEach { (key, label) ->
                        FilterChip(
                            selected = state.adminFilterStatus == key,
                            onClick = { onSelectFilter(key) },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (state.adminFeedback != null) {
                item {
                    Text(
                        text = state.adminFeedback,
                        color = ApproveGreen,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (filteredDrivers.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = strings.noDriversQueue,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(filteredDrivers, key = { it.driver.driverId.ifEmpty { it.driver.id } }) { row ->
                    val driverId = row.driver.driverId.ifEmpty { row.driver.id }
                    AdminDriverCard(
                        row = row,
                        isArabic = state.isArabic,
                        strings = strings,
                        onApprove = { onApproveDriver(driverId) },
                        onSuspend = { onSuspendDriver(driverId) },
                        onReviewDocuments = { approved -> onReviewDocuments(driverId, approved) },
                        onOpenDocument = onOpenDocument
                    )
                }
            }

            item {
                Text(
                    text = if (state.isArabic) "الشكاوى ورسائل الدعم" else "Support tickets",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = OasisTeal
                )
            }

            val openTickets = supportTickets.filter { it.status == "open" }
            if (openTickets.isEmpty()) {
                item {
                    Text(
                        text = if (state.isArabic) "لا توجد شكاوى مفتوحة" else "No open support tickets",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(openTickets, key = { it.id }) { ticket ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(ticket.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${ticket.userName} • ${ticket.userRole}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(ticket.message, style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(
                                onClick = { onResolveSupportTicket(ticket.id) },
                                modifier = Modifier.fillMaxWidth().testTag("resolve_ticket_${ticket.id}")
                            ) {
                                Text(if (state.isArabic) "تمت المعالجة" else "Mark resolved")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminStatTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = OasisTeal,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AdminDriverCard(
    row: CombinedDriverAdminRow,
    isArabic: Boolean,
    strings: UiStrings,
    onApprove: () -> Unit,
    onSuspend: () -> Unit,
    onReviewDocuments: (Boolean) -> Unit = {},
    onOpenDocument: (String) -> Unit = {}
) {
    val driver = row.driver
    val license = row.license
    val driverId = driver.driverId.ifEmpty { driver.id }

    val badgeBg: Color
    val badgeFg: Color
    when (driver.status) {
        "approved" -> {
            badgeBg = ApproveGreenContainer
            badgeFg = ApproveGreen
        }
        "suspended" -> {
            badgeBg = RejectRedContainer
            badgeFg = RejectRed
        }
        else -> {
            badgeBg = DesertAmberContainer
            badgeFg = DesertAmber
        }
    }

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
                        text = driver.displayName.ifBlank { driverId.takeLast(6) },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = license?.phone?.ifBlank { "-" } ?: "-",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = driver.status.uppercase(),
                        color = badgeFg,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            val tier = VehicleTier.fromKey(driver.vehicleType)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ratingLabel = if (row.avgRating != null) {
                    val rounded = (row.avgRating * 10.0).roundToInt() / 10.0
                    "★ $rounded (${row.ratedCount}) • ${row.completedCount} ${if (isArabic) "مشوار" else "trips"}"
                } else {
                    if (isArabic) "بدون تقييمات بعد (${row.completedCount} مشوار)" else "No ratings yet (${row.completedCount} trips)"
                }
                val isLowRating = row.avgRating != null && row.avgRating < 4.0
                Surface(
                    color = if (isLowRating) RejectRedContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = ratingLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isLowRating) RejectRed else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (tier == VehicleTier.TAXI) {
                    Surface(
                        color = DesertAmberContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isArabic) "تاكسي — شروط صارمة" else "TAXI — Strict Check",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = DesertAmber,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Text(
                text = "${driver.vehicleModel.ifBlank { "-" }} (${driver.vehicleColor.ifBlank { "-" }}) • ${driver.plate.ifBlank { "-" }} • ${if (isArabic) tier.labelAr else tier.labelEn}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = if (isArabic) {
                    "الاسم بالرخصة: ${license?.licenseName?.ifBlank { "-" } ?: "-"} • رخصة القيادة: ${license?.driverLicenseNumber?.ifBlank { "-" } ?: "-"} • رخصة العربية: ${license?.vehicleLicenseNumber?.ifBlank { "-" } ?: "-"} • الحالة: ${driver.vehicleCondition.ifBlank { "-" }}"
                } else {
                    "License Name: ${license?.licenseName?.ifBlank { "-" } ?: "-"} • Driver Lic: ${license?.driverLicenseNumber?.ifBlank { "-" } ?: "-"} • Vehicle Lic: ${license?.vehicleLicenseNumber?.ifBlank { "-" } ?: "-"} • Condition: ${driver.vehicleCondition.ifBlank { "-" }}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val documents = row.documents
            Text(
                text = if (isArabic) {
                    "المستندات: " + when (documents?.status) {
                        "approved" -> "معتمدة ✓"
                        "rejected" -> "مرفوضة"
                        "pending" -> "تحت المراجعة"
                        else -> "لم تُرفع بعد"
                    }
                } else {
                    "Documents: " + when (documents?.status) {
                        "approved" -> "approved ✓"
                        "rejected" -> "rejected"
                        "pending" -> "pending review"
                        else -> "not uploaded"
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
            if (documents != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (documents.driverLicensePath.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onOpenDocument(documents.driverLicensePath) },
                            modifier = Modifier.weight(1f).testTag("view_driver_license_$driverId")
                        ) { Text(if (isArabic) "رخصة القيادة" else "Licence", maxLines = 1) }
                    }
                    if (documents.vehicleLicensePath.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onOpenDocument(documents.vehicleLicensePath) },
                            modifier = Modifier.weight(1f).testTag("view_vehicle_license_$driverId")
                        ) { Text(if (isArabic) "رخصة العربية" else "Vehicle", maxLines = 1) }
                    }
                    if (documents.nationalIdPath.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onOpenDocument(documents.nationalIdPath) },
                            modifier = Modifier.weight(1f).testTag("view_national_id_$driverId")
                        ) { Text(if (isArabic) "البطاقة" else "ID", maxLines = 1) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onReviewDocuments(true) },
                        enabled = documents.status != "approved",
                        modifier = Modifier.weight(1f).testTag("approve_documents_$driverId")
                    ) { Text(if (isArabic) "اعتماد المستندات" else "Approve docs", maxLines = 1) }
                    OutlinedButton(
                        onClick = { onReviewDocuments(false) },
                        enabled = documents.status != "rejected",
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RejectRed),
                        modifier = Modifier.weight(1f).testTag("reject_documents_$driverId")
                    ) { Text(if (isArabic) "رفض المستندات" else "Reject docs", maxLines = 1) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onApprove,
                    enabled = driver.status != "approved",
                    colors = ButtonDefaults.buttonColors(containerColor = ApproveGreen),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("approve_driver_$driverId")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(strings.approve)
                }
                OutlinedButton(
                    onClick = onSuspend,
                    enabled = driver.status != "suspended",
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RejectRed),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("suspend_driver_$driverId")
                ) {
                    Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(4.dp))
                    Text(strings.suspend)
                }
            }
        }
    }
}

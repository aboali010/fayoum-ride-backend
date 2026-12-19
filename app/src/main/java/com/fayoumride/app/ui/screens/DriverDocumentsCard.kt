package com.fayoumride.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fayoumride.app.data.DriverDocumentsFs
import com.fayoumride.app.ui.theme.OasisTeal

/**
 * Driver document upload: driving licence, vehicle licence, national ID.
 * Files go to private Cloud Storage; only the driver and admin can read them.
 */
@Composable
fun DriverDocumentsCard(
    isArabic: Boolean,
    documents: DriverDocumentsFs?,
    onUploadDocument: (String, Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val licenceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) onUploadDocument("driver_license", uri) }
    val vehicleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) onUploadDocument("vehicle_license", uri) }
    val nationalIdLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) onUploadDocument("national_id", uri) }

    val statusText = when (documents?.status) {
        "approved" -> if (isArabic) "المستندات معتمدة ✓" else "Documents approved ✓"
        "rejected" -> if (isArabic)
            "المستندات مرفوضة، ارفع صور أوضح" + documents?.reviewNote.orEmpty().let { if (it.isBlank()) "" else ": $it" }
        else "Documents rejected, upload clearer images" +
            documents?.reviewNote.orEmpty().let { if (it.isBlank()) "" else ": $it" }
        "pending" -> if (isArabic) "المستندات تحت مراجعة الإدارة" else "Documents pending admin review"
        else -> if (isArabic) "لسه ما رفعتش مستندات" else "No documents uploaded yet"
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isArabic) "مستندات السائق" else "Driver documents",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OasisTeal
            )
            Text(
                text = if (isArabic)
                    "ارفع صورة واضحة لرخصة القيادة ورخصة العربية والبطاقة. الملفات خاصة ومحدش يقدر يشوفها غيرك والإدارة."
                else "Upload clear photos of your driving licence, vehicle licence and national ID. Files are private; only you and the admin can view them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            DocumentUploadRow(
                label = if (isArabic) "رخصة القيادة" else "Driving licence",
                uploaded = !documents?.driverLicensePath.isNullOrBlank(),
                isArabic = isArabic,
                testTag = "upload_driver_license",
                onClick = { licenceLauncher.launch("image/*") }
            )
            DocumentUploadRow(
                label = if (isArabic) "رخصة العربية" else "Vehicle licence",
                uploaded = !documents?.vehicleLicensePath.isNullOrBlank(),
                isArabic = isArabic,
                testTag = "upload_vehicle_license",
                onClick = { vehicleLauncher.launch("image/*") }
            )
            DocumentUploadRow(
                label = if (isArabic) "البطاقة الشخصية" else "National ID",
                uploaded = !documents?.nationalIdPath.isNullOrBlank(),
                isArabic = isArabic,
                testTag = "upload_national_id",
                onClick = { nationalIdLauncher.launch("image/*") }
            )
        }
    }
}

@Composable
private fun DocumentUploadRow(
    label: String,
    uploaded: Boolean,
    isArabic: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label + if (uploaded) " ✓" else "",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(top = 10.dp)
        )
        OutlinedButton(onClick = onClick, modifier = Modifier.testTag(testTag)) {
            Text(
                if (uploaded) {
                    if (isArabic) "استبدال" else "Replace"
                } else {
                    if (isArabic) "رفع صورة" else "Upload"
                }
            )
        }
    }
}

package com.fayoumride.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SupportTicketCard(
    isArabic: Boolean,
    feedback: String?,
    isSending: Boolean,
    onSubmit: (String, String) -> Unit
) {
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (isArabic) "الدعم والشكاوى" else "Support & complaints",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isArabic)
                    "ابعت مشكلتك للإدارة من داخل التطبيق. لا تكتب كلمات مرور أو بيانات بطاقات."
                else
                    "Send a message to the support team. Never include passwords or payment-card details.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = subject,
                onValueChange = { subject = it.take(100) },
                label = { Text(if (isArabic) "عنوان الشكوى" else "Subject") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("support_subject")
            )
            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(2000) },
                label = { Text(if (isArabic) "اشرح المشكلة" else "Describe the issue") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("support_message")
            )
            if (feedback != null) {
                Text(
                    text = feedback,
                    color = if (feedback.startsWith("✓")) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Button(
                onClick = { onSubmit(subject.trim(), message.trim()) },
                enabled = !isSending && subject.trim().length >= 4 && message.trim().length >= 10,
                modifier = Modifier.fillMaxWidth().testTag("submit_support_ticket")
            ) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp),
                        strokeWidth = 2.dp
                    )
                }
                Text(if (isArabic) "إرسال للدعم" else "Send to support")
            }
        }
    }
}

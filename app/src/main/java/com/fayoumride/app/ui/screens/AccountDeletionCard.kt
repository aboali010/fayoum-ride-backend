package com.fayoumride.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * In-app account deletion entry point (Google Play requirement).
 * Shows an explicit confirmation explaining what is deleted and what is
 * retained in anonymized form before anything happens.
 */
@Composable
fun DeleteAccountButton(
    isArabic: Boolean,
    isDeleting: Boolean,
    feedback: String?,
    onDeleteAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showConfirm by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        TextButton(
            onClick = { showConfirm = true },
            enabled = !isDeleting,
            modifier = Modifier.fillMaxWidth().testTag("delete_account_button")
        ) {
            Text(
                text = if (isDeleting) {
                    if (isArabic) "جاري حذف الحساب…" else "Deleting account…"
                } else {
                    if (isArabic) "حذف الحساب نهائياً" else "Delete my account permanently"
                },
                color = MaterialTheme.colorScheme.error
            )
        }
        if (feedback != null) {
            Text(
                text = feedback,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = {
                Text(if (isArabic) "حذف الحساب نهائياً؟" else "Delete your account permanently?")
            },
            text = {
                Text(
                    if (isArabic) {
                        "سيتم حذف ملفك الشخصي وبيانات السائق والرخص ورسائل الدعم وحساب تسجيل الدخول. " +
                            "المشاوير المنتهية ستُحفظ بدون اسمك (تظهر كـ«مستخدم محذوف») عشان الطرف التاني يحتفظ بسجل مشاويره وأرباحه، ولأغراض منع الاحتيال. " +
                            "لو عندك مشوار شغال أو مستني سواق، ألغه الأول. الإجراء ده مش ممكن التراجع عنه."
                    } else {
                        "Your profile, driver and licence data, support messages and sign-in account will be deleted. " +
                            "Finished rides are kept without your name (shown as “Deleted user”) so the other party keeps their trip and earnings record, and for fraud prevention. " +
                            "Cancel any active or searching ride first. This cannot be undone."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirm = false
                        onDeleteAccount()
                    },
                    modifier = Modifier.testTag("confirm_delete_account")
                ) {
                    Text(
                        text = if (isArabic) "احذف حسابي" else "Delete my account",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text(if (isArabic) "إلغاء" else "Cancel")
                }
            }
        )
    }
}

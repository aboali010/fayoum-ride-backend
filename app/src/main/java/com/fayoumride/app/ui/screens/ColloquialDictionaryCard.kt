package com.fayoumride.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Original Egyptian colloquial phrases for friendly rider/driver communication.
 * The copy is newly written and is not dialogue copied from any film or script.
 */
@Composable
fun ColloquialDictionaryCard(isArabic: Boolean) {
    var showDictionary by remember { mutableStateOf(false) }

    val phrases = if (isArabic) {
        listOf(
            "ولا يهمك" to "يعني بسيطة، متشغلش بالك وأنا هظبط الموضوع.",
            "على مهلك" to "خد وقتك، مفيش داعي للاستعجال.",
            "أنا عند نقطة الركوب" to "أنا واقف في المكان اللي اتفقنا نتقابل فيه.",
            "قربت أوصل" to "فاضل وقت قليل وأبقى عندك.",
            "الدنيا زحمة شوية" to "الطريق واقف أو ماشي ببطء، فممكن أتأخر دقايق.",
            "خلّينا واضحين" to "نتفق على التفاصيل من الأول عشان محدش يتفاجئ.",
            "تمام كده" to "اتفقنا، وكل حاجة واضحة.",
            "تحت أمرك" to "أنا جاهز أساعدك في حدود المشوار.",
            "معلش حصل تأخير" to "آسف على التأخير، وشكرًا إنك استنيت.",
            "وصلنا بالسلامة" to "الحمد لله وصلنا، ويارب يكون مشوارك مريح.",
            "حقك عليّا" to "أنا آسف، وخلّينا نحل الموضوع بهدوء.",
            "ربنا يسهّل" to "إن شاء الله الأمور تمشي كويس."
        )
    } else {
        listOf(
            "ولا يهمك" to "No problem; I'll help sort it out.",
            "على مهلك" to "Take your time; there is no need to rush.",
            "أنا عند نقطة الركوب" to "I'm waiting at the agreed pickup point.",
            "قربت أوصل" to "I'm almost there.",
            "الدنيا زحمة شوية" to "Traffic is a little heavy, so I may be a few minutes late.",
            "خلّينا واضحين" to "Let's agree on the details up front.",
            "تمام كده" to "All set; everything is clear.",
            "تحت أمرك" to "Happy to help within the trip arrangements.",
            "معلش حصل تأخير" to "Sorry for the delay, and thanks for waiting.",
            "وصلنا بالسلامة" to "We've arrived safely. Hope you had a comfortable trip.",
            "حقك عليّا" to "I'm sorry; let's resolve this calmly.",
            "ربنا يسهّل" to "Hope everything goes smoothly."
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isArabic) "قاموس الكلام البلدي" else "Everyday Egyptian Phrases",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isArabic) {
                    "كلام بسيط ولطيف يخلّي التعامل بين الراكب والسواق أسهل. جُمل من تأليفنا وبروح كوميديا زمان، مش حوار منقول من الفيلم."
                } else {
                    "Friendly original phrases to make rider-driver conversations easier. Written in a classic Egyptian comedy spirit, not copied from a film."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { showDictionary = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isArabic) "افتح القاموس" else "Open phrasebook")
            }
        }
    }

    if (showDictionary) {
        AlertDialog(
            onDismissRequest = { showDictionary = false },
            title = {
                Text(if (isArabic) "كلامنا على قدّنا" else "Everyday Egyptian")
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    phrases.forEach { (phrase, meaning) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = phrase,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = meaning,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDictionary = false }) {
                    Text(if (isArabic) "تمام يا باشا" else "Got it")
                }
            }
        )
    }
}

package fi.jakab.yearinseconds.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fi.jakab.yearinseconds.data.MAX_LENGTH_MS
import fi.jakab.yearinseconds.data.MIN_LENGTH_MS
import java.math.BigDecimal
import kotlin.math.roundToLong

/** "1.5" for 1500 ms, "2" for 2000 ms. */
fun plainSeconds(ms: Long): String =
    BigDecimal(ms).divide(BigDecimal(1000)).stripTrailingZeros().toPlainString()

/** Parses "1.5" or "1,5" into milliseconds within the allowed length range, or null. */
fun parseSeconds(text: String): Long? =
    text.trim().replace(',', '.').toDoubleOrNull()
        ?.let { (it * 1000).roundToLong() }
        ?.takeIf { it in MIN_LENGTH_MS..MAX_LENGTH_MS }

/** A length in seconds: type any value (e.g. 1.25) or step by half a second. */
@Composable
fun SecondsField(valueMs: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    // Re-synced from the value whenever it changes, so typing "1." keeps the dot until "1.5".
    var text by remember(valueMs) { mutableStateOf(plainSeconds(valueMs)) }
    val valid = parseSeconds(text) != null
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = { onChange((valueMs - 500).coerceIn(MIN_LENGTH_MS, MAX_LENGTH_MS)) },
            contentPadding = PaddingValues(horizontal = 10.dp),
        ) { Text("−0.5") }
        OutlinedTextField(
            value = text,
            onValueChange = { t ->
                text = t
                parseSeconds(t)?.let(onChange)
            },
            singleLine = true,
            isError = !valid,
            suffix = { Text("s") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(110.dp),
        )
        OutlinedButton(
            onClick = { onChange((valueMs + 500).coerceIn(MIN_LENGTH_MS, MAX_LENGTH_MS)) },
            contentPadding = PaddingValues(horizontal = 10.dp),
        ) { Text("+0.5") }
    }
}

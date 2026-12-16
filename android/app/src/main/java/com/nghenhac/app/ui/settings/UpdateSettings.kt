package com.nghenhac.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nghenhac.app.appContainer
import com.nghenhac.app.data.update.UpdateChecker.Outcome
import kotlinx.coroutines.launch

@Composable
internal fun UpdateSettings() {
    val updates = LocalContext.current.appContainer.updateChecker
    val enabled by updates.enabled.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }

    Section("Cập nhật")
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Báo khi có bản mới", modifier = Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = updates::setEnabled)
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Bản ${updates.current}")
            val result = when {
                checking -> "Đang kiểm tra"
                outcome == Outcome.UP_TO_DATE -> "Đang là bản mới nhất"
                outcome == Outcome.NEW_VERSION -> "Có bản mới, xem thẻ phía dưới"
                outcome == Outcome.NO_NETWORK -> "Không kết nối được, thử lại sau"
                else -> null
            }
            if (result != null) Hint(result)
        }
        OutlinedButton(
            enabled = !checking,
            onClick = {
                scope.launch {
                    checking = true
                    try {
                        outcome = updates.check()
                    } finally {
                        checking = false
                    }
                }
            },
        ) { Text("Kiểm tra") }
    }
}
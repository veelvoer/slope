package be.veelvoer.slope.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import be.veelvoer.slope.R
import be.veelvoer.slope.data.UpdateInfo
import be.veelvoer.slope.data.UpdateState

/** One card for every update state: available -> downloading (progress) -> installing, plus errors. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateCard(state: UpdateState, onInstall: (UpdateInfo) -> Unit, onCancel: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    fun open(url: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    val container = if (state is UpdateState.Failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer
    when (state) {
        UpdateState.Idle -> return
        else -> Card(modifier, shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = container)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state) {
                    UpdateState.Checking -> { Text(stringResource(R.string.update_checking), style = MaterialTheme.typography.titleMedium); LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                    UpdateState.UpToDate -> { Text(stringResource(R.string.up_to_date), style = MaterialTheme.typography.titleLarge)
                        TextButton(onDismiss) { Text(stringResource(R.string.ok)) } }
                    is UpdateState.Available -> {
                        Text(stringResource(R.string.update_available, state.info.version), style = MaterialTheme.typography.titleLarge)
                        if (state.info.sizeBytes > 0) Text("%.1f MB".format(state.info.sizeBytes / 1_048_576.0), style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ onInstall(state.info) }, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.update_now), style = MaterialTheme.typography.titleMedium) }
                            TextButton({ open(state.info.pageUrl) }) { Text(stringResource(R.string.update_notes)) }
                            TextButton(onDismiss) { Text(stringResource(R.string.later)) }
                        }
                    }
                    is UpdateState.Downloading -> {
                        val pct = (state.progress * 100).toInt()
                        Text(stringResource(R.string.update_downloading, state.info.version, pct), style = MaterialTheme.typography.titleMedium)
                        LinearWavyProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$pct%" })
                        TextButton(onCancel) { Text(stringResource(R.string.cancel)) }
                    }
                    is UpdateState.NeedsPermission -> {
                        Text(stringResource(R.string.update_permission), style = MaterialTheme.typography.bodyLarge)
                        Button({ onInstall(state.info) }, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.update_retry)) }
                    }
                    is UpdateState.Installing -> { Text(stringResource(R.string.update_installing), style = MaterialTheme.typography.titleMedium); LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                    is UpdateState.Failed -> {
                        Text(state.message, style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.info?.let { i -> Button({ onInstall(i) }) { Text(stringResource(R.string.update_retry)) }
                                TextButton({ open(i.pageUrl) }) { Text(stringResource(R.string.update_notes)) } }
                            TextButton(onDismiss) { Text(stringResource(R.string.ok)) }
                        }
                    }
                    UpdateState.Idle -> {}
                }
            }
        }
    }
}

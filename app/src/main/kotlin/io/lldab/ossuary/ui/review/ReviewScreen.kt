package io.lldab.ossuary.ui.review

import io.lldab.ossuary.ui.MarkedTitle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.ui.CardImage
import io.lldab.ossuary.ui.collection.statusText
import io.lldab.ossuary.ui.picker.PrintingPicker
import io.lldab.ossuary.ui.tappable
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(container: AppContainer) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<Card?>(null) }
    val items = reviewItems(state)

    if (items.isEmpty()) {
        Text("Every Card has an exact Printing.", Modifier.padding(16.dp), color = OnSurfaceMuted)
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(items, key = { if (it is ReviewItem.Refused) "r:" + it.refusal.id else "c:" + (it as ReviewItem.ToIdentify).card.uuid }) { item ->
            when (item) {
                is ReviewItem.Refused -> Column(Modifier.padding(12.dp)) {
                    Text("hearth refused: ${item.refusal.summary}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    Text(item.refusal.reason, style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
                    TextButton(onClick = { scope.launch { container.collection.dismissRefusal(item.refusal.id) } }) { Text("Dismiss") }
                }
                is ReviewItem.ToIdentify -> {
                    val c = item.card
                    Row(Modifier.tappable { picking = c }, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Cards from the photo scanner show their photo crop (spec "Review").
                        val url = if (c.hasCrop) container.cropUrl(c.uuid) else c.scryfallId?.let { container.imageUrl(it) }
                        CardImage(url, Modifier.size(width = 60.dp, height = 84.dp))
                        Column {
                            MarkedTitle(c.name ?: "Unidentified Card", c.finish, style = MaterialTheme.typography.bodyMedium)
                            Text(listOfNotNull(statusText(c.status), c.set?.let { "${it.uppercase()} #${c.number}" },
                                "scanned ${Money.day(c.scannedAt)}").joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
                        }
                    }
                }
            }
            HorizontalDivider()
        }
    }

    picking?.let { c ->
        PrintingPicker(container, c.name, c.lang, null, onPick = { p ->
            picking = null
            scope.launch { container.collection.confirm(c.uuid, p) }
        }, onDismiss = { picking = null })
    }
}

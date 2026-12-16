// M11 spike, Compose Multiplatform for web (JS build). Throwaway: it answers "does this work well on the iPhone?"
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.skiko.wasm.onWasmReady

private class Item(val name: String, done: Boolean = false) {
    var done by mutableStateOf(done)
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    onWasmReady {
        ComposeViewport(document.body!!) { App() }
    }
}

@Composable
private fun App() {
    val items = remember { mutableStateListOf<Item>() }
    var text by remember { mutableStateOf("") }
    val size = remember { window.asDynamic().wpSpike.pageSizeKb() as Int }
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Well Provisioned: Compose test", style = MaterialTheme.typography.headlineSmall)
                Text("Type a few items, tick some, and try VoiceOver. Items are not saved here: this page only tests typing, VoiceOver, size and offline start.")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(text, { text = it }, label = { Text("Item") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        if (text.isNotBlank()) items.add(Item(text.trim()))
                        text = ""
                    }) { Text("Add") }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(items) { item ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(item.done, role = Role.Checkbox) { item.done = it },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(item.done, onCheckedChange = null)
                            Text(item.name, Modifier.padding(start = 12.dp))
                        }
                    }
                }
                Text("This page downloaded about $size KB before Compose started (0 once it is cached).")
            }
        }
    }
}

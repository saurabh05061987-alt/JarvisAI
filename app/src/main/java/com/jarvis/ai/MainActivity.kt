package com.jarvis.ai

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

data class Msg(val fromUser: Boolean, val text: String)
class Confirm(val text: String, val result: CompletableDeferred<Boolean>)

class JarvisVM(app: Application) : AndroidViewModel(app) {
    val msgs = mutableStateListOf<Msg>()
    var status by mutableStateOf("Ready")
    var busy by mutableStateOf(false)
    var confirm by mutableStateOf<Confirm?>(null)
    val store = SecureStore(app)
    private val history = mutableListOf<JSONObject>()
    private var job: Job? = null
    private val tools = Tools(app) { text ->
        val d = CompletableDeferred<Boolean>()
        confirm = Confirm(text, d)
        d.await()
    }
    private val agent = Agent({ store.apiKey }, tools)
    val voice = Voice(app, { send(it) }, { status = it })

    fun send(text: String) {
        if (text.isBlank() || busy) return
        msgs.add(Msg(true, text))
        history.add(JSONObject().put("role", "user").put("content", text))
        busy = true; status = "Soch raha hoon…"
        job = viewModelScope.launch {
            try {
                val r = agent.run(history)
                msgs.add(Msg(false, r)); voice.speak(r)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                msgs.add(Msg(false, "Error: ${e.message}"))
            } finally { busy = false; status = "Ready" }
        }
    }

    fun stop() {
        job?.cancel(); voice.stopSpeaking()
        confirm?.result?.complete(false); confirm = null
        busy = false; status = "Roka gaya"
    }

    override fun onCleared() { voice.shutdown() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val vm = ViewModelProvider(this)[JarvisVM::class.java]
        setContent {
            val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) vm.voice.listen() else vm.status = "Mic permission chahiye"
            }
            MaterialTheme(colorScheme = darkColorScheme()) {
                JarvisScreen(vm) {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) vm.voice.listen()
                    else perm.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }
}

private val Cyan = Color(0xFF00E5FF)

@Composable
fun Orb(active: Boolean) {
    val t = rememberInfiniteTransition(label = "orb")
    val s by t.animateFloat(0.85f, 1.1f,
        infiniteRepeatable(tween(if (active) 600 else 1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "s")
    Canvas(Modifier.size(130.dp)) {
        val r = size.minDimension / 2
        drawCircle(Color(0x2200E5FF), r * s)
        drawCircle(Color(0x5500E5FF), r * 0.72f * s)
        drawCircle(Cyan, r * 0.5f, style = Stroke(4f))
        drawCircle(Cyan, r * 0.12f, center = Offset(center.x, center.y))
    }
}

@Composable
fun JarvisScreen(vm: JarvisVM, onMic: () -> Unit) {
    var showSettings by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(vm.msgs.size) { if (vm.msgs.isNotEmpty()) list.animateScrollToItem(vm.msgs.size - 1) }

    Column(Modifier.fillMaxSize().background(Color(0xFF05070D))
        .statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("J.A.R.V.I.S", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { showSettings = true }) { Text("⚙ Settings", color = Cyan) }
        }
        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { Orb(vm.busy) }
        Text(vm.status, color = Color.Gray, modifier = Modifier.align(Alignment.CenterHorizontally))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), state = list,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.msgs) { m ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                    Text(m.text, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp))
                            .background(if (m.fromUser) Color(0xFF0B3A4A) else Color(0xFF141A26)).padding(10.dp))
                }
            }
        }
        if (vm.busy) {
            Button(onClick = { vm.stop() }, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB00020))) { Text("⏹ STOP") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Jarvis se kuch kaho…") },
                keyboardOptions = KeyboardOptions.Default, maxLines = 3)
            Button(onClick = { vm.send(input); input = "" }, enabled = !vm.busy) { Text("➤") }
            Button(onClick = onMic, enabled = !vm.busy,
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Color.Black)) { Text("🎤") }
        }
    }

    vm.confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { c.result.complete(false); vm.confirm = null },
            title = { Text("Confirm karein") }, text = { Text(c.text) },
            confirmButton = { TextButton({ c.result.complete(true); vm.confirm = null }) { Text("Haan") } },
            dismissButton = { TextButton({ c.result.complete(false); vm.confirm = null }) { Text("Nahi") } }
        )
    }
    if (showSettings) {
        var key by remember { mutableStateOf(vm.store.apiKey) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Settings") },
            text = {
                OutlinedTextField(key, { key = it }, label = { Text("Anthropic API key") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true)
            },
            confirmButton = { TextButton({ vm.store.apiKey = key; showSettings = false }) { Text("Save") } },
            dismissButton = { TextButton({ showSettings = false }) { Text("Cancel") } }
        )
    }
}

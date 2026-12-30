package org.vietnom.app

import android.graphics.Typeface
import android.os.Build
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SpeechState {
    var busy by mutableStateOf(false)
}

fun showHome(activity: MainActivity, speech: SpeechState, bridge: MainActivity.SpeechBridge) {
    activity.enableEdgeToEdge()
    activity.setContent {
        val dark = isSystemInDarkTheme()
        val colors = when {
            Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(activity)
            Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(activity)
            dark -> darkColorScheme(primary = Color(0xFF85D5BE), primaryContainer = Color(0xFF004F43),
                onPrimaryContainer = Color(0xFFBBF7E6), background = Color(0xFF101513))
            else -> lightColorScheme(primary = Color(0xFF006B58), primaryContainer = Color(0xFFC4F1E2),
                onPrimaryContainer = Color(0xFF00382D), background = Color(0xFFF5FAF7))
        }
        MaterialTheme(colorScheme = colors) {
            Surface(Modifier.fillMaxSize(), color = colors.background) {
                Translator(speech.busy, bridge::speakSegments)
            }
        }
    }
}

@Composable
private fun Translator(busy: Boolean, speak: (String) -> Unit) {
    val assets = LocalContext.current.assets
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    var input by rememberSaveable { mutableStateOf("") }
    var large by rememberSaveable { mutableStateOf(false) }
    var dictionary by remember { mutableStateOf<Dictionary?>(null) }
    var failed by remember { mutableStateOf(false) }
    var font by remember { mutableStateOf<FontFamily?>(null) }
    LaunchedEffect(assets) {
        font = withContext(Dispatchers.IO) {
            runCatching { FontFamily(Typeface.createFromAsset(assets, "han-nom-khai.ttf")) }.getOrNull()
        }
        dictionary = withContext(Dispatchers.IO) { runCatching { Dictionary(assets) }.getOrNull() }
        failed = dictionary == null
    }
    val engine = dictionary
    val result = remember(input, engine) { engine?.convert(input) }
    val output = result?.text.orEmpty()
    val gap = Arrangement.spacedBy(16.dp)
    val shape = RoundedCornerShape(28.dp)
    val editor: @Composable (Modifier) -> Unit = { modifier ->
        Surface(modifier, shape = shape, color = colors.surfaceContainerLow) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("国语字 · Tiếng Việt", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { input = "" }, enabled = input.isNotEmpty()) { Text("清空") }
                }
                TextField(input, { if (it.length <= 800) input = it }, Modifier.fillMaxWidth(),
                    minLines = 4, maxLines = 8, textStyle = MaterialTheme.typography.titleLarge,
                    placeholder = { Text("输入越南语，试试 Việt Nam") },
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent))
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${input.length} / 800", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    FilledTonalButton(onClick = { engine?.let { speak(it.segments(input)) } },
                        enabled = !busy && engine != null && input.isNotBlank()) {
                        Icon(Icons.Default.PlayArrow, null)
                        Text(if (busy) "朗读中…" else "朗读")
                    }
                }
            }
        }
    }
    val reader: @Composable (Modifier) -> Unit = { modifier ->
        Surface(modifier, shape = shape, color = colors.primaryContainer) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("汉喃字 · Hán Nôm", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { large = !large }) { Text(if (large) "标准字" else "大字") }
                }
                SelectionContainer {
                    Text(output.ifEmpty { "转换结果会显示在这里" },
                        Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(vertical = 12.dp),
                        fontFamily = if (output.isEmpty()) null else font,
                        fontSize = if (output.isEmpty()) 16.sp else if (large) 40.sp else 30.sp,
                        lineHeight = if (large) 56.sp else 44.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        failed -> "词典加载失败"
                        result == null -> "正在加载词典…"
                        input.isBlank() -> "离线转换"
                        result.foreign + result.unknown == 0 -> "全部匹配"
                        else -> "外来词 ${result.foreign} · 未收词 ${result.unknown}"
                    }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { clipboard.setText(AnnotatedString(output)) },
                        enabled = output.isNotEmpty()) { Text("复制结果") }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
        val wide = maxWidth >= 720.dp
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), gap) {
            Text("越喃  ·  Việt Nôm", style = MaterialTheme.typography.headlineMedium, color = colors.primary)
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                editor(Modifier.weight(1f))
                reader(Modifier.weight(1f))
            } else {
                editor(Modifier.fillMaxWidth())
                reader(Modifier.fillMaxWidth())
            }
        }
    }
}

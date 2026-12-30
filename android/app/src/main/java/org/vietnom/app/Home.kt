package org.vietnom.app

import android.graphics.Typeface
import android.os.Build
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextDecoration
import java.text.Normalizer
import android.content.Intent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.delay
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
    var label by mutableStateOf("")
    var start by mutableIntStateOf(-1)
    var end by mutableIntStateOf(-1)
    fun mark(from: Int, until: Int) {
        start = from
        end = until
        if (from >= 0) label = "朗读中"
    }
}

private const val sample = "Tôi yêu tiếng Việt và văn hóa Việt Nam."

@Composable
private fun Setting(title: String, checked: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Switch(checked, update)
    }
}

@Composable
private fun About() {
    val uri = LocalUriHandler.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp)) {
        Text("越喃 · Việt Nôm", style = MaterialTheme.typography.headlineMedium)
        Text("2.0.0-alpha09   /   汉喃转换实验室")
        InfoDeck()
        Text("词典资料仅供研究与教育使用")
        TextButton({ uri.openUri("https://huggingface.co/hynt/Zipformer-30M-RNNT-6000h") }) {
            LinkMark()
            Text("越南语识别 · hynt / ZipFormer 30M")
        }
        TextButton({ uri.openUri("https://creativecommons.org/licenses/by-nc-nd/4.0/") }) {
            LinkMark()
            Text("模型许可 · CC BY-NC-ND 4.0")
        }
        TextButton({ uri.openUri("https://www.hannom-rcv.org/converter/?uiLang=zh") }) {
            LinkMark()
            Text("词典来源 · 汉喃研究与应用会转换器")
        }
        TextButton({ uri.openUri("https://github.com/villager1314/Viet-Nom") }) { LinkMark(); Text("GitHub · Viet-Nom") }
    }
}

fun showHome(activity: MainActivity, speech: SpeechState, bridge: MainActivity.SpeechBridge) {
    activity.enableEdgeToEdge()
    val prefs = activity.getSharedPreferences("reader", 0)
    val selected = when (activity.intent.action) {
        Intent.ACTION_PROCESS_TEXT -> activity.intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
        Intent.ACTION_SEND -> activity.intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
        else -> null
    }?.toString()
    val initial = selected?.take(800)?.dropLastWhile { it.isHighSurrogate() } ?: sample
    if (selected != null && selected.length > 800)
        android.widget.Toast.makeText(activity,"已取选文前 800 个字符",android.widget.Toast.LENGTH_LONG).show()
    activity.setContent {
        // Keep both assets alive while navigating between tabs.
        val assets = activity.assets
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
        var page by rememberSaveable { mutableIntStateOf(0) }
        var dynamic by remember { mutableStateOf(prefs.getBoolean("dynamic", true)) }
        var mode by remember { mutableIntStateOf(prefs.getInt("mode", 0)) }
        var size by remember { mutableFloatStateOf(prefs.getFloat("size", 30f)) }
        var rate by remember { mutableFloatStateOf(prefs.getFloat("rate", .93f)) }
        val dark = if (mode == 0) isSystemInDarkTheme() else mode == 2
        val colors = when {
            dynamic && Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(activity)
            dynamic && Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(activity)
            dark -> darkColorScheme(primary = Color(0xFFFFB4A7), onPrimary = Color(0xFF5B190F),
                primaryContainer = Color(0xFF512D28), onPrimaryContainer = Color(0xFFFFEAE4),
                background = Color(0xFF191311), surfaceContainerLow = Color(0xFF241E1B))
            else -> lightColorScheme(primary = Color(0xFF993B2F), primaryContainer = Color(0xFFF5E6D5),
                onPrimaryContainer = Color(0xFF3A251F), background = Color(0xFFFFFBF5),
                surfaceContainerLow = Color(0xFFF6F1E9))
        }
        MaterialTheme(colorScheme = colors) {
            val holder = rememberSaveableStateHolder()
            BackHandler(page != 0) { page = 0 }
            Scaffold(containerColor = colors.background, bottomBar = {
                NavigationBar {
                    listOf("转换" to Icons.Default.Edit, "设置" to Icons.Default.Settings,
                        "关于" to Icons.Default.Info).forEachIndexed { i, (name, icon) ->
                        NavigationBarItem(page == i, { page = i }, { Icon(icon, null) }, label = { Text(name) })
                    }
                }
            }) { insets ->
                Box(Modifier.padding(insets).consumeWindowInsets(insets).imePadding()) {
                    holder.SaveableStateProvider(page) {
                        when (page) {
                            0 -> Translator(speech, initial, selected == null, size, dictionary, font, failed, bridge::stop) { bridge.speakSegments(it, rate) }
                            1 -> Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                                Arrangement.spacedBy(16.dp)) {
                                Text("设置", style = MaterialTheme.typography.headlineMedium)
                                if (Build.VERSION.SDK_INT >= 31) Setting("壁纸动态取色", dynamic) {
                                    dynamic = it
                                    prefs.edit().putBoolean("dynamic", it).apply()
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("跟随系统", "浅色", "深色").forEachIndexed { i, name ->
                                        FilterChip(mode == i, {
                                            mode = i
                                            prefs.edit().putInt("mode", i).apply()
                                        }, { Text(name) })
                                    }
                                }
                                Text("汉喃字号   ${size.toInt()} sp")
                                Slider(size, { size = it }, valueRange = 20f..48f, steps = 13,
                                    onValueChangeFinished = { prefs.edit().putFloat("size", size).apply() })
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("朗读速度   %.2f ×".format(rate), Modifier.weight(1f))
                                    TextButton({
                                        rate = .93f
                                        prefs.edit().putFloat("rate", rate).apply()
                                    }) { Text("恢复原速") }
                                }
                                Slider(rate, { rate = it }, valueRange = .6f..1.5f,
                                    onValueChangeFinished = { prefs.edit().putFloat("rate", rate).apply() })
                            }
                            else -> About()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Translator(speech: SpeechState, initial: String, isExample: Boolean, size: Float, dictionary: Dictionary?, font: FontFamily?, failed: Boolean, stop: () -> Unit, speak: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    var input by rememberSaveable { mutableStateOf(initial) }
    var demo by rememberSaveable { mutableStateOf(initial == sample && isExample) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied, input) { if (copied) { delay(1400); copied = false } }
    var large by rememberSaveable { mutableStateOf(false) }
    val engine = dictionary

    val label = speech.label
    var expand by rememberSaveable { mutableStateOf(true) }
    val rawInput = remember(input) { Normalizer.normalize(input, Normalizer.Form.NFC) }
    val expanded = remember(rawInput, expand) { Abbreviations.expand(rawInput, expand) }
    val normalized = expanded.text
    val result = remember(normalized, engine) { engine?.convert(normalized) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val offsets = mutableListOf<Int>()
    val tokens = result?.tokens.orEmpty()
    var choices by rememberSaveable { mutableStateOf(android.os.Bundle()) }
    var picked by remember(input) { mutableIntStateOf(-1) }
    val current = tokens.getOrNull(picked)
    val from = speech.start
    val until = speech.end
    val highlight = SpanStyle(background = colors.primary, color = colors.onPrimary)
    val display = buildAnnotatedString {
        tokens.forEachIndexed { index, token ->
            val value = choices.getString(index.toString()) ?: token.options.first()
            val offset = length
            offsets.add(offset)
            append(value)
            if (token.options.size > 1) {
                addStyle(SpanStyle(textDecoration = TextDecoration.Underline), offset, length)
                addStringAnnotation("candidate", index.toString(), offset, length)
            }
            if (token.start < until && token.end > from) addStyle(highlight, offset, length)
        }
    }
    val output = display.text
    val context = LocalContext.current
    val glyphPattern = remember { Regex("""(?s).\p{M}*""") }
    val glyphs = remember(output) { glyphPattern.findAll(output).toList() }
    var selected by remember(output, normalized) { mutableIntStateOf(-1) }
    val glyph = glyphs.getOrNull(selected)
    if (glyph != null) {
        val tokenIndex = offsets.indexOfLast { it <= glyph.range.first }
        val start = offsets[tokenIndex]
        val end = offsets.getOrNull(tokenIndex + 1) ?: output.length
        AlertDialog(onDismissRequest = { selected = -1 },
            title = { Text(glyph.value, fontFamily = font, fontSize = 42.sp) },
            text = {
                Column {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(glyph.value))
                        selected = -1
                        android.widget.Toast.makeText(context, "已复制单字", android.widget.Toast.LENGTH_SHORT).show()
                    }) { Text("复制这个字") }
                    TextButton(onClick = {
                        val paste = clipboard.getText()?.text?.trim().orEmpty()
                        if (paste.isEmpty() || !glyphPattern.matches(paste)) {
                            android.widget.Toast.makeText(context, "请先复制一个字", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            val value = output.substring(start, glyph.range.first) + paste +
                                output.substring(glyph.range.last + 1, end)
                            choices = android.os.Bundle(choices).apply { putString(tokenIndex.toString(), value) }
                            copied = false
                            selected = -1
                        }
                    }) { Text("粘贴替换这个字") }
                    if (choices.containsKey(tokenIndex.toString())) TextButton(onClick = {
                        choices = android.os.Bundle(choices).apply { remove(tokenIndex.toString()) }
                        copied = false
                        selected = -1
                    }) { Text("恢复原字") }
                }
            }, confirmButton = { TextButton({ selected = -1 }) { Text("取消") } })
    }
    if (current != null) {
        AlertDialog(onDismissRequest = { picked = -1 },
            title = { Text(normalized.substring(current.start,current.end) + "  ·  " + (choices.getString(picked.toString()) ?: current.options.first()), fontFamily = font) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    current.options.chunked(4).forEach { row ->
                        Row {
                            row.forEach { option ->
                                TextButton(onClick = {
                                    choices = android.os.Bundle(choices).apply { putString(picked.toString(), option) }
                                    copied = false
                                    picked = -1
                                }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) {
                                    Text(option, fontFamily = font, fontSize = 26.sp)
                                }
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton({ picked = -1 }) { Text("取消") } })
    }
    val gap = Arrangement.spacedBy(16.dp)
    val shape = RoundedCornerShape(28.dp)
    var dictating by remember { mutableStateOf(false) }
    val editor: @Composable (Modifier) -> Unit = { modifier ->
        Surface(modifier, shape = shape, color = colors.surfaceContainerLow) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("国语字 · Tiếng Việt", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    VoiceButton(enabled = label.isEmpty(), onBusy = { dictating = it }) { words ->
                        val previous = if (demo) "" else input.trimEnd()
                        demo = false
                        val joined = if (previous.isEmpty()) words else "$previous $words"
                        if (joined.length > 800) android.widget.Toast.makeText(context, "最多保留 800 个字符", android.widget.Toast.LENGTH_LONG).show()
                        input = joined.take(800).dropLastWhile { it.isHighSurrogate() }
                        choices = android.os.Bundle()
                        copied = false
                    }
                    TextButton(onClick = { input = ""; choices = android.os.Bundle() }, enabled = !dictating && label.isEmpty() && input.isNotEmpty()) { Text("清空") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("展开越南语简写", Modifier.weight(1f))
                    Switch(expand, { expand = it; choices = android.os.Bundle(); picked = -1 }, enabled = label.isEmpty())
                }
                TextField(input, { if (it.length <= 800 && input != it) { input = it; demo = false; choices = android.os.Bundle() } }, Modifier.fillMaxWidth(),
                    readOnly = dictating || label.isNotEmpty(),
                    visualTransformation = VisualTransformation { original ->
                        val styled = buildAnnotatedString {
                            append(original)
                            if (from >= 0 && until <= normalized.length && until > from && original.text == rawInput) addStyle(highlight, expanded.starts[from], expanded.ends[until - 1])
                        }
                        TransformedText(styled, OffsetMapping.Identity)
                    },
                    minLines = 4, maxLines = 8, textStyle = MaterialTheme.typography.titleLarge,
                    placeholder = { Text("输入越南语，试试 Việt Nam") },
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent))
                if (normalized != rawInput) Text(normalized, Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (from >= 0 && until in (from+1)..normalized.length) normalized.substring(from, until) else "${input.length} / 800", Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    FilledTonalButton(onClick = { if (label.isNotEmpty()) stop() else engine?.let { input = rawInput; speak(it.segments(normalized)) } },
                        enabled = label.isNotEmpty() || (!dictating && engine != null && input.isNotBlank())) {
                        if (label.isEmpty()) Icon(Icons.Default.PlayArrow, null)
                        Text(if (label.isEmpty()) "朗读" else "$label · 停止")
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
                if (output.isNotEmpty()) Text("轻点下划线换字 · 长按单字复制或粘贴", style = MaterialTheme.typography.labelMedium)
                Box {
                    Text(if (output.isEmpty()) AnnotatedString("转换结果会显示在这里") else display,
                        Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(vertical = 12.dp)
                            .pointerInput(display.text, normalized, tokens) {
                                detectTapGestures(onLongPress = { point ->
                                    val measured = layout
                                    if (measured != null && measured.layoutInput.text.text == display.text) {
                                        selected = glyphs.indexOfFirst { item ->
                                            point in measured.getBoundingBox(item.range.first)
                                        }
                                    }
                                }) { point ->
                                    val measured = layout ?: return@detectTapGestures
                                    if (measured.layoutInput.text.text != display.text) return@detectTapGestures
                                    val hit = offsets.indices.firstOrNull { n ->
                                        point in measured.getBoundingBox(offsets[n])
                                    } ?: return@detectTapGestures
                                    if (tokens[hit].options.size > 1) picked = hit
                                }
                            },
                        onTextLayout = { layout = it },
                        fontFamily = if (output.isEmpty()) null else font,
                        fontSize = if (output.isEmpty()) 16.sp else if (large) (size + 10).sp else size.sp,
                        lineHeight = (size + if (large) 24 else 14).sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(8.dp)) {
                        drawCircle(if (failed || (result?.foreign ?: 0) + (result?.unknown ?: 0) > 0)
                            colors.error else colors.primary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(when {
                        failed -> "词典加载失败"
                        result == null -> "正在加载词典…"
                        input.isBlank() -> "离线转换"
                        result.foreign + result.unknown == 0 -> "全部匹配"
                        else -> "外来词 ${result.foreign} · 未收词 ${result.unknown}"
                    }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { clipboard.setText(AnnotatedString(output)); copied = true },
                        enabled = output.isNotEmpty()) { Text(if (copied) "已复制" else "复制结果") }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), gap) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(androidx.compose.ui.graphics.lerp(colors.primary, Color.Black, 0.62f))
                .padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(painterResource(R.drawable.nom_logo), null, Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)))
                Column {
                    Text("越喃 · Việt Nôm", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Text("让越南语，回到汉喃字的笔画里。",
                        color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = gap) {
                editor(Modifier.weight(1f))
                Icon(Icons.Default.ArrowForward, "转为汉喃字", Modifier.align(Alignment.CenterVertically), tint = colors.primary)
                reader(Modifier.weight(1f))
            } else {
                editor(Modifier.fillMaxWidth())
                Icon(Icons.Default.KeyboardArrowDown, "转为汉喃字", Modifier.align(Alignment.CenterHorizontally), tint = colors.primary)
                reader(Modifier.fillMaxWidth())
            }
        }
    }
}

package org.vietnom.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex

@Composable
fun LinkMark() {
    Icon(painterResource(R.drawable.link_mark), null, Modifier.size(19.dp))
    Spacer(Modifier.width(8.dp))
}

private val notes = listOf("常用字优先" to "同一个国语字可对应多个汉喃字，默认显示词典中的首选常用字。",
            "关于读音" to "越南语使用内置模型离线朗读。外来词交给手机系统语音，联网情况取决于系统语音服务。",
            "生僻字显示" to "内置 Han-Nom Khai 字体，支持部分 Unicode 扩展区字符。"
        )

@Composable
fun InfoDeck() {
    var front by rememberSaveable { mutableIntStateOf(0) }
    val palette = MaterialTheme.colorScheme
    val papers = listOf(palette.primaryContainer, palette.secondaryContainer, palette.tertiaryContainer)
    val inks = listOf(palette.onPrimaryContainer, palette.onSecondaryContainer, palette.onTertiaryContainer)
    val suits = listOf("♦", "♠", "♥")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Layout(modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(vertical = 12.dp),
            content = {
                notes.forEachIndexed { index, (title, detail) ->
                    val side = when ((index - front + 3) % 3) { 0 -> 0f; 1 -> 1f; else -> -1f }
                    val x by animateFloatAsState(side, tween(340), label = "spread")
                    val lift by animateFloatAsState(kotlin.math.abs(side), tween(340), label = "lift")
                    val shape = RoundedCornerShape(17.dp)
                    Surface(
                        modifier = Modifier.zIndex(if (index == front) 2f else 0f)
                            .graphicsLayer {
                                rotationZ = 13f * x
                                translationX = size.width * 0.255f * x
                                translationY = size.width * 0.19f * lift
                            }.clickable(onClickLabel = if (index == front) "下一张" else title) {
                                front = if (index == front) (front + 1) % 3 else index
                            },
                        shape = shape, color = papers[index], contentColor = inks[index],
                        border = BorderStroke(1.dp, inks[index].copy(alpha = .23f)),
                        shadowElevation = if (index == front) 7.dp else 2.dp
                    ) {
                        Column(Modifier.padding(8.dp)
                            .border(1.dp, inks[index].copy(alpha = .24f), RoundedCornerShape(11.dp))
                            .padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("0${index + 1}", fontWeight = FontWeight.Bold)
                                Text(suits[index], fontSize = 21.sp)
                            }
                            Column(Modifier.padding(vertical = 12.dp)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(detail, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(suits[index], fontSize = 21.sp)
                                Text("0${index + 1}", Modifier.graphicsLayer { rotationZ = 180f })
                            }
                        }
                    }
                }
            }) { measurables, constraints ->
            val w = (constraints.maxWidth * .55f).toInt().coerceAtLeast(1)
            val h = maxOf((w * 1.43f).toInt(), measurables.maxOf { it.maxIntrinsicHeight(w) })
            val cards = measurables.map { it.measure(Constraints.fixed(w, h)) }
            layout(constraints.maxWidth, h + (w * .32f).toInt()) {
                cards.forEach { it.place((constraints.maxWidth - w) / 2, 0) }
            }
        }
        Text("轻点切换   ${front + 1} / 3", style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant)
    }
}

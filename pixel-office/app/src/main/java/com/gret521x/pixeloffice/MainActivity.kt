package com.gret521x.pixeloffice

import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

private val Night = Color(0xFF111925)
private val Mint = Color(0xFF75E0B3)
private val Dialogue = listOf(
    "Mia: stand-up in 5!", "Dex: pushed the build ✨", "Pip: coffee break? ☕",
    "Mia: nice work, team!", "Dex: checking it now...", "Pip: let's ship it!"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PixelOfficeApp() }
    }
}

@Composable
private fun PixelOfficeApp() {
    var conversation by remember { mutableIntStateOf(0) }
    val motion = rememberInfiniteTransition(label = "office motion")
    val cycle by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Restart),
        label = "walk cycle"
    )
    val bubble by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18000), RepeatMode.Restart),
        label = "chat cycle"
    )

    MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Night, surface = Color(0xFF1A2634))) {
        Surface(modifier = Modifier.fillMaxSize(), color = Night) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PIXEL OFFICE", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                        Text("DAY 01  •  TEAM FLOOR", color = Mint, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    Text("● LIVE", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }

                OfficeScene(
                    cycle = cycle,
                    conversation = conversation,
                    bubbleStep = (bubble * Dialogue.size).toInt().coerceIn(0, Dialogue.lastIndex),
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 16.dp)
                )

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("3 agents  ·  2 chatting", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text("Mia and Dex are planning the next build", color = Color(0xFF9EADBD), fontSize = 11.sp)
                    }
                    Button(
                        onClick = { conversation++ },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF10231D))
                    ) { Text("Talk  💬", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun OfficeScene(cycle: Float, conversation: Int, bubbleStep: Int, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.aspectRatio(1.6f)) {
        val sx = size.width / 320f
        val sy = size.height / 200f
        scale(sx, sy, pivot = Offset.Zero) {
            drawOffice()
            // Desk workers: tiny alternating arm/head motion to sell the work loop.
            val workBob = if (cycle < .5f) 0f else 1f
            drawAgent(72f, 111f - workBob, hair = Color(0xFF75482E), shirt = Color(0xFF56B58C), walk = 0f)
            drawAgent(142f, 111f + workBob, hair = Color(0xFF282A35), shirt = Color(0xFFDF8B50), walk = 0f)

            // Pip strolls between the office and lounge, with a crisp two-step walk cycle.
            val route = (cycle * 2f) % 2f
            val pipX = if (route < 1f) 171f + route * 49f else 220f - (route - 1f) * 49f
            val pipY = if (pipX > 190f) 130f else 157f
            drawAgent(pipX, pipY, hair = Color(0xFFE2C47A), shirt = Color(0xFF78A9ED), walk = cycle)

            // The conversational pair gets a rotating, lightweight in-world chat bubble.
            val say = Dialogue[(bubbleStep + conversation) % Dialogue.size]
            drawBubble(233f, 103f, say)
        }
    }
}

private fun DrawScope.drawOffice() {
    val ink = Color(0xFF171B25)
    // Outer walls and room floors.
    box(0f, 0f, 320f, 200f, ink)
    box(4f, 4f, 188f, 192f, Color(0xFF76533C))
    box(196f, 4f, 120f, 192f, Color(0xFF426989))
    box(4f, 4f, 188f, 25f, Color(0xFF28394B))
    box(196f, 4f, 120f, 28f, Color(0xFF28394B))

    // Pixel floorboards and cozy rug.
    for (y in 34..193 step 10) {
        box(5f, y.toFloat(), 186f, 1f, Color(0xFF694831))
        val offset = if ((y / 10) % 2 == 0) 20f else 58f
        for (x in generateSequence(offset) { it + 76f }.takeWhile { it < 190f }) box(x, y.toFloat(), 1f, 10f, Color(0xFF694831))
    }
    for (y in 38..192 step 16) for (x in 198..314 step 16) box(x.toFloat(), y.toFloat(), 1f, 1f, Color(0xFF4A7595))

    // Bookshelves, framed art, and wall clock.
    box(18f, 10f, 44f, 4f, Color(0xFF9A6B45)); box(18f, 20f, 44f, 4f, Color(0xFF9A6B45))
    for (x in 20..58 step 6) { box(x.toFloat(), 8f, 3f, 7f, listOf(Color(0xFFDF7A68), Color(0xFFE5D29B), Color(0xFF86BFA4))[(x / 6) % 3]); box(x.toFloat(), 17f, 3f, 6f, Color(0xFF7E9EC7)) }
    box(89f, 13f, 12f, 12f, Color(0xFFE4E7E7)); box(91f, 15f, 8f, 8f, Color(0xFFCB645D)); box(95f, 16f, 1f, 4f, Color.White); box(95f, 19f, 3f, 1f, Color.White)
    box(131f, 10f, 43f, 4f, Color(0xFF9A6B45)); box(131f, 20f, 43f, 4f, Color(0xFF9A6B45))
    for (x in 133..170 step 7) box(x.toFloat(), 8f, 4f, 7f, Color(0xFFDFC58A))

    // Workstations, CRTs, keyboards, rolling chairs.
    desk(40f, 72f); desk(111f, 72f)
    box(61f, 57f, 20f, 13f, Color(0xFFDFE5E5)); box(64f, 60f, 14f, 7f, Color(0xFF477C67)); box(68f, 70f, 6f, 2f, Color(0xFFBEC9CE))
    box(132f, 57f, 20f, 13f, Color(0xFFDFE5E5)); box(135f, 60f, 14f, 7f, Color(0xFF302B48)); box(139f, 70f, 6f, 2f, Color(0xFFBEC9CE))
    box(65f, 77f, 16f, 2f, Color(0xFFDDD7CC)); box(136f, 77f, 16f, 2f, Color(0xFFDDD7CC))
    chair(71f, 91f); chair(141f, 91f)

    // Meeting table and a tiny plant/coffee corner.
    box(43f, 137f, 76f, 32f, Color(0xFF68462F)); box(46f, 134f, 70f, 28f, Color(0xFFC0915D))
    for (x in listOf(48f, 106f)) for (y in listOf(130f, 162f)) chair(x, y)
    box(20f, 171f, 20f, 20f, Color(0xFFB78755)); box(26f, 163f, 9f, 9f, Color(0xFF477F5C)); box(29f, 157f, 6f, 8f, Color(0xFF559768))
    box(183f, 180f, 7f, 12f, Color(0xFFDBD6C8)); box(185f, 177f, 3f, 3f, Color(0xFF414652))

    // Lounge: sofa, armchair, low coffee table and a checkerboard threshold.
    box(218f, 76f, 45f, 16f, Color(0xFF7D244A)); box(220f, 73f, 41f, 14f, Color(0xFFB83E68)); box(221f, 75f, 39f, 2f, Color(0xFFD36A88))
    box(211f, 99f, 15f, 38f, Color(0xFF7D244A)); box(208f, 102f, 15f, 32f, Color(0xFFB83E68))
    box(258f, 99f, 15f, 38f, Color(0xFF7D244A)); box(261f, 102f, 15f, 32f, Color(0xFFB83E68))
    box(224f, 143f, 39f, 15f, Color(0xFF7D244A)); box(226f, 140f, 35f, 14f, Color(0xFFB83E68))
    box(228f, 108f, 32f, 27f, Color(0xFF76513A)); box(230f, 106f, 28f, 25f, Color(0xFFC0915D)); box(238f, 116f, 8f, 5f, Color(0xFFE2E4E0)); box(240f, 115f, 4f, 2f, Color(0xFF775D4A))
    for (x in 196..316 step 8) for (y in 173..195 step 8) if (((x / 8) + (y / 8)) % 2 == 0) box(x.toFloat(), y.toFloat(), 8f, 8f, Color(0xFFD8D9D5))
    box(274f, 180f, 38f, 11f, Color(0xFF9F744D)); box(276f, 177f, 34f, 7f, Color(0xFFC0915D))
    // Door opening between rooms.
    box(192f, 84f, 5f, 42f, Color(0xFF28394B))
}

private fun DrawScope.desk(x: Float, y: Float) {
    box(x, y + 4f, 54f, 3f, Color(0xFF6B4931))
    box(x + 2f, y, 50f, 22f, Color(0xFFC0925D))
    box(x + 3f, y + 21f, 3f, 7f, Color(0xFF586572)); box(x + 47f, y + 21f, 3f, 7f, Color(0xFF586572))
}

private fun DrawScope.chair(x: Float, y: Float) {
    box(x, y, 10f, 5f, Color(0xFF5AA576)); box(x + 1f, y + 5f, 8f, 2f, Color(0xFF496052)); box(x + 3f, y + 7f, 2f, 3f, Color(0xFF855A49))
}

private fun DrawScope.drawAgent(x: Float, feetY: Float, hair: Color, shirt: Color, walk: Float) {
    val stride = if (walk == 0f) 0f else if (sin(walk * Math.PI * 4).toFloat() > 0) 2f else -2f
    box(x - 6f, feetY - 2f, 12f, 2f, Color(0x55302D35))
    // legs/feet
    box(x - 4f, feetY - 8f, 3f, 6f + stride, Color(0xFF273243)); box(x + 1f, feetY - 8f, 3f, 6f - stride, Color(0xFF273243))
    box(x - 5f, feetY - 2f + stride, 4f, 2f, Color(0xFFE0D8CE)); box(x + 1f, feetY - 2f - stride, 4f, 2f, Color(0xFFE0D8CE))
    // torso and arms
    box(x - 5f, feetY - 15f, 10f, 8f, shirt)
    box(x - 7f, feetY - 14f, 2f, 6f, shirt); box(x + 5f, feetY - 14f, 2f, 6f, shirt)
    box(x - 7f, feetY - 8f, 2f, 2f, Color(0xFFFFD1AC)); box(x + 5f, feetY - 8f, 2f, 2f, Color(0xFFFFD1AC))
    // face, hair and eyes
    box(x - 4f, feetY - 22f, 8f, 7f, Color(0xFFFFD1AC))
    box(x - 5f, feetY - 23f, 10f, 4f, hair); box(x - 5f, feetY - 21f, 2f, 4f, hair); box(x + 3f, feetY - 21f, 2f, 3f, hair)
    box(x - 2f, feetY - 19f, 1f, 1f, Color(0xFF292431)); box(x + 2f, feetY - 19f, 1f, 1f, Color(0xFF292431))
}

private fun DrawScope.drawBubble(x: Float, y: Float, text: String) {
    box(x - 43f, y - 37f, 88f, 21f, Color(0xFF15202D))
    box(x - 42f, y - 36f, 86f, 19f, Color(0xFFFFF3D8))
    box(x - 8f, y - 17f, 5f, 4f, Color(0xFFFFF3D8))
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            color = android.graphics.Color.rgb(36, 43, 53)
            textSize = 6.1f
            typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
            isAntiAlias = false
        }
        canvas.nativeCanvas.drawText(text.take(21), x - 38f, y - 24f, paint)
    }
}

private fun DrawScope.box(x: Float, y: Float, width: Float, height: Float, color: Color) {
    drawRect(color, Offset(x, y), Size(width, height))
}

// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.moneytracker.R
import kotlinx.coroutines.delay

/** Brand plum (sampled from the icon art) + cream — fixed in both themes. */
private val SplashPlum = Color(0xFF6B4BAA)
private val SplashCream = Color(0xFFFFF8F0)

const val SPLASH_SLOGAN = "Your family's map and money, simplified."

/**
 * Animated brand moment after the system splash: the pin emblem pops in
 * with a spring, the title rises, then the slogan types itself in word by
 * word over a breathing shimmer bar. Hands off via [onFinished].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnimatedSplash(onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(2200)
        onFinished()
    }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }

    // Emblem: springy pop-in (scale + fade together).
    val emblemScale by animateFloatAsState(
        targetValue = if (started) 1f else 0.4f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "emblemScale"
    )
    val emblemAlpha by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(500),
        label = "emblemAlpha"
    )
    // Shimmer bar breathing loop.
    val shimmer by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "shimmerAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SplashPlum),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.splash_icon),
                contentDescription = "Family",
                modifier = Modifier
                    .size(148.dp)
                    .graphicsLayer {
                        scaleX = emblemScale
                        scaleY = emblemScale
                        alpha = emblemAlpha
                    }
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(24.dp))
            AnimatedVisibility(
                visible = started,
                enter = fadeIn(tween(600, delayMillis = 350)) +
                    slideInVertically(tween(600, delayMillis = 350)) { it / 2 }
            ) {
                Text(
                    "Family",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = SplashCream,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(12.dp))
            // Slogan: word-by-word cascade.
            FlowRow(
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                SPLASH_SLOGAN.split(" ").forEachIndexed { i, word ->
                    // Fade-only: slide/size animation would reflow FlowRow and
                    // make later words jump as earlier ones pop in.
                    AnimatedVisibility(
                        visible = started,
                        enter = fadeIn(tween(350, delayMillis = 800 + i * 130)),
                    ) {
                        Text(
                            word,
                            fontSize = 16.sp,
                            color = SplashCream.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            AnimatedVisibility(
                visible = started,
                enter = fadeIn(tween(600, delayMillis = 1600))
            ) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = shimmer))
                )
            }
        }
    }
}

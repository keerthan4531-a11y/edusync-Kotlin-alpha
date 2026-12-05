package com.edusync.mobile.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.edusync.mobile.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val IntroBackgroundColor = Color(0xFF0A0A0C)
private const val MIN_INTRO_DISPLAY_MS = 1400L

@Composable
fun EduSyncAnimatedIntro(
    isAppReady: Boolean,
    onIntroFinished: () -> Unit
) {
    val screenAlpha = remember { Animatable(1f) }
    val currentIsAppReady by rememberUpdatedState(isAppReady)
    val currentOnIntroFinished by rememberUpdatedState(onIntroFinished)

    LaunchedEffect(Unit) {
        val startedAtMs = SystemClock.elapsedRealtime()
        snapshotFlow { currentIsAppReady }.first { it }
        val elapsedMs = SystemClock.elapsedRealtime() - startedAtMs
        val remainingHoldMs = (MIN_INTRO_DISPLAY_MS - elapsedMs).coerceAtLeast(0L)
        if (remainingHoldMs > 0L) {
            delay(remainingHoldMs)
        }
        screenAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
        )
        currentOnIntroFinished()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = screenAlpha.value }
            .background(IntroBackgroundColor)
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        val minDimension = if (maxWidth < maxHeight) maxWidth else maxHeight
        val spinnerSize = (minDimension * 0.072f).coerceIn(24.dp, 32.dp)
        val spinnerBottomPadding = (maxHeight * 0.085f).coerceIn(48.dp, 88.dp)

        // Matches Theme.EduSync.Splash (@dimen/splashscreen_icon_size_no_background = 288dp) 1:1
        // so the opening logo keeps one consistent size with zero scale jump.
        Image(
            painter = painterResource(id = R.drawable.ic_splash_logo),
            contentDescription = "EduSync",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.Center)
                .size(288.dp)
        )

        CircularProgressIndicator(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = spinnerBottomPadding)
                .size(spinnerSize),
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.22f),
            strokeWidth = 2.5.dp
        )
    }
}

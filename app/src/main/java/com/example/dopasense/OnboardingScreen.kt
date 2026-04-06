package com.example.dopasense

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { 6 })
    val coroutineScope = rememberCoroutineScope()

    val advanceToNextPage: () -> Unit = {
        if (pagerState.currentPage < 5) {
            coroutineScope.launch {
                pagerState.animateScrollToPage(pagerState.currentPage + 1)
            }
        } else {
            val prefs = context.getSharedPreferences("DopaSensePrefs", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("hasCompletedOnboarding", true).apply()
            onFinish()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f)
        ) { page ->
            when (page) {
                0 -> OnboardingPage(
                    icon = "🌱",
                    title = "Welcome to DopaSense",
                    description = "Your mindful companion for digital wellbeing. We help you track your screen time and build healthier habits."
                )
                1 -> OnboardingPageWithOptionalSkip(
                    icon = "📊",
                    title = "Usage Tracking",
                    description = "To calculate your dopamine score, we need to see how much time you spend on your apps.\n\n(Required for the dashboard)",
                    primaryButtonText = "Grant Usage Access",
                    onPrimaryClick = {
                        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    },
                    onSkipClick = advanceToNextPage
                )
                2 -> OnboardingPageWithOptionalSkip(
                    icon = "🛡️",
                    title = "The Shield",
                    description = "To ensure your background timers aren't killed, we use Android's Accessibility service as a protective shield.\n\nPrivacy First: We do not read your screen or track keystrokes. We only use this to keep your timers alive.\n\nWe provide mindful notifications. There are no hard lockdowns.\n\n(Look for 'Installed apps' or 'Downloaded apps' to find Dopasense and ON)",
                    primaryButtonText = "Enable Background Shield",
                    onPrimaryClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onSkipClick = advanceToNextPage
                )
                3 -> OnboardingPageWithOptionalSkip(
                    icon = "🔋",
                    title = "Unlimited Engine",
                    description = "Phones aggressively pause background apps. Set battery to 'Unrestricted' so your alerts fire exactly on time.\n\nHighly Optimized: Because our background tracker only wakes up for a split-second every 5 minutes, DopaSense uses very little battery.",
                    primaryButtonText = "Set Battery to Unrestricted",
                    onPrimaryClick = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    },
                    onSkipClick = advanceToNextPage
                )
                4 -> DetailedAutoStartPadlockPage()
                5 -> OnboardingPage(
                    icon = "✨",
                    title = "You're All Set!",
                    description = "Your phone is now a tool, not a trap. Let's head to your dashboard."
                )
            }
        }

        // Progress Dots
        Row(
            modifier = Modifier
                .wrapContentHeight()
                .fillMaxWidth()
                .padding(bottom = 32.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(pagerState.pageCount) { iteration ->
                val color = if (pagerState.currentPage == iteration) Color(0xFF14B8A6) else Color.DarkGray
                Box(
                    modifier = Modifier
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(color)
                        .size(10.dp)
                )
            }
        }

        Button(
            onClick = advanceToNextPage,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF14B8A6)),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = if (pagerState.currentPage == 5) "Go to Dashboard" else "Next",
                color = Color.Black,
                modifier = Modifier.padding(8.dp),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun OnboardingPage(icon: String, title: String, description: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(icon, fontSize = 80.sp)
        Spacer(modifier = Modifier.height(24.dp))
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(16.dp))
        Text(description, color = Color.LightGray, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun OnboardingPageWithOptionalSkip(
    icon: String,
    title: String,
    description: String,
    primaryButtonText: String,
    onPrimaryClick: () -> Unit,
    onSkipClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(icon, fontSize = 80.sp)
        Spacer(modifier = Modifier.height(24.dp))
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(16.dp))
        Text(description, color = Color.LightGray, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 22.sp)
        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onPrimaryClick,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF374151)),
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Text(primaryButtonText, color = Color.White, modifier = Modifier.padding(4.dp))
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(onClick = onSkipClick) {
            Text("I'll do this later", color = Color.Gray)
        }
    }
}

@Composable
fun DetailedAutoStartPadlockPage() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("🔒", fontSize = 60.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Text("Ultimate Armor", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "Some phones kill background apps. Do these 2 manual steps to make DopaSense immortal:",
            color = Color.LightGray,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E2E)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("1. Enable Auto-Start", color = Color(0xFF14B8A6), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("• Open your phone's main Settings.\n• Go to Apps > DopaSense.\n• Turn ON 'Auto-start' (or Allow Background Activity).", color = Color.LightGray, fontSize = 13.sp, lineHeight = 20.sp)

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = Color.DarkGray, thickness = 1.dp)
                Spacer(modifier = Modifier.height(16.dp))

                Text("2. Lock in Recent Apps", color = Color(0xFF14B8A6), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("• Swipe up from the bottom of your screen to open Recent Apps.\n• Tap the icon or arrow above the DopaSense window.\n• Tap 'Lock' (a small padlock will appear).", color = Color.LightGray, fontSize = 13.sp, lineHeight = 20.sp)
            }
        }
    }
}
package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizResultSummary
import com.example.data.model.UserProfile
import com.example.data.model.formatPoints
import com.example.ui.theme.Gold400
import com.example.ui.theme.Gold600
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.launch

@Composable
fun QuizScreen(
    profile: UserProfile,
    questions: List<QuizQuestion>,
    isLoadingQuestions: Boolean,
    savedResult: QuizResultSummary?,
    onLoadQuestions: () -> Unit,
    onSubmitScore: suspend (score: Int) -> Result<QuizResultSummary>,
    onFinishToHome: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var started by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableIntStateOf(0) }
    val selectedAnswers = remember { mutableStateMapOf<Int, Int>() }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val previewBanner = if (LocalInspectionMode.current) painterResource(R.drawable.img_quiz_banner) else null

    LaunchedEffect(Unit) { onLoadQuestions() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when {
                    savedResult != null -> {
                        // Result Celebration Screen
                        AsyncImage(
                            model = R.drawable.img_quiz_banner,
                            contentDescription = "جائزة اختبار الترحيب",
                            placeholder = previewBanner,
                            error = previewBanner,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(24.dp)),
                        )
                        Text(
                            text = "مبارك يا ${profile.displayName}!",
                            style = MaterialTheme.typography.headlineLarge,
                            textAlign = TextAlign.Center,
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = null,
                                    tint = Gold600,
                                    modifier = Modifier.size(48.dp),
                                )
                                Text(
                                    text = "إجاباتك الصحيحة: ${savedResult.score} من ${savedResult.total}",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    text = "+${formatPoints(savedResult.rewardPoints)} نقطة",
                                    style = MaterialTheme.typography.displayMedium,
                                    color = IncomeGreen,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "تمت إضافة المكافأة إلى محفظتك بأمان ومرة واحدة فقط عند التسجيل.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        Button(
                            onClick = onFinishToHome,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("quiz_enter_wallet_button"),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                text = "الدخول إلى محفظتي",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    !started -> {
                        // Intro Screen showing reward tiers
                        AsyncImage(
                            model = R.drawable.img_quiz_banner,
                            contentDescription = "اختبار الترحيب والمكافآت",
                            placeholder = previewBanner,
                            error = previewBanner,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(24.dp)),
                        )
                        Text(
                            text = "اختبار الترحيب والمكافأة",
                            style = MaterialTheme.typography.headlineLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "أجب عن 10 أسئلة عشوائية متوسطة الصعوبة لتحصل على رصيدك الافتتاحي من النقاط. يُتاح الاختبار مرة واحدة فقط لكل حساب.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "شرائح مكافأة النقاط",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                RewardTierRow("0 إلى 2 إجابات صحيحة", "100 نقطة")
                                RewardTierRow("3 إلى 4 إجابات صحيحة", "250 نقطة")
                                RewardTierRow("5 إلى 6 إجابات صحيحة", "500 نقطة")
                                RewardTierRow("7 إلى 8 إجابات صحيحة", "750 نقطة")
                                RewardTierRow("9 إلى 10 إجابات صحيحة", "1,000 نقطة")
                            }
                        }

                        Button(
                            onClick = { started = true },
                            enabled = !isLoadingQuestions && questions.size == 10,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .testTag("quiz_start_button"),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            if (isLoadingQuestions || questions.size < 10) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text("جارٍ تجهيز الأسئلة...")
                            } else {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    text = "ابدأ الاختبار الآن",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    else -> {
                        val question = questions[currentIndex]
                        val progress = (currentIndex + 1f) / questions.size.toFloat()
                        val selectedOption = selectedAnswers[currentIndex]

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "السؤال ${currentIndex + 1} من ${questions.size}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    text = question.category,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )

                        AnimatedContent(
                            targetState = currentIndex,
                            label = "quiz_question_transition",
                        ) { idx ->
                            val q = questions[idx]
                            val chosen = selectedAnswers[idx]
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(24.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                ) {
                                    Text(
                                        text = q.questionText,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(20.dp),
                                    )
                                }

                                q.options.forEachIndexed { optIdx, optText ->
                                    val isChosen = chosen == optIdx
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .border(
                                                width = if (isChosen) 2.dp else 1.dp,
                                                color = if (isChosen) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant
                                                },
                                                shape = RoundedCornerShape(18.dp),
                                            )
                                            .clickable { selectedAnswers[idx] = optIdx }
                                            .testTag("quiz_option_$optIdx"),
                                        color = if (isChosen) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 15.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (isChosen) {
                                                    Icons.Rounded.CheckCircle
                                                } else {
                                                    Icons.Rounded.RadioButtonUnchecked
                                                },
                                                contentDescription = null,
                                                tint = if (isChosen) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Text(
                                                text = optText,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        errorMessage?.let { msg ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = msg,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        val isLast = currentIndex == questions.lastIndex
                        Button(
                            onClick = {
                                errorMessage = null
                                if (!isLast) {
                                    currentIndex += 1
                                } else {
                                    isSubmitting = true
                                    val score = questions.indices.count { i ->
                                        selectedAnswers[i] == questions[i].correctIndex.toInt()
                                    }
                                    scope.launch {
                                        onSubmitScore(score)
                                            .onFailure { err ->
                                                errorMessage = err.message ?: "تعذر حفظ نتيجة الاختبار."
                                            }
                                        isSubmitting = false
                                    }
                                }
                            },
                            enabled = selectedOption != null && !isSubmitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("quiz_next_submit_button"),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else {
                                Text(
                                    text = if (isLast) "إنهاء الاختبار واستلام النقاط" else "السؤال التالي",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (!isLast) {
                                    Spacer(Modifier.size(6.dp))
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RewardTierRow(label: String, reward: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            color = Gold400.copy(alpha = 0.22f),
            shape = RoundedCornerShape(50),
        ) {
            Text(
                text = reward,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

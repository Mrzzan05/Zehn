package com.zehn.app.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zehn.app.data.ClientSettings
import com.zehn.app.ui.components.voiceProviderDisplayName
import com.zehn.app.ui.theme.ZehnSpacing
import com.zehn.app.ui.theme.ZehnTheme
import com.zehn.app.ui.theme.toPersianDigits

@Composable
fun OnboardingScreen(
    initial: ClientSettings,
    onFinish: (settings: ClientSettings, launchVoiceImmediately: Boolean) -> Unit,
    onSkip: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic

    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 5

    var serverUrl by remember(initial) { mutableStateOf(initial.serverUrl) }
    var model by remember(initial) { mutableStateOf(initial.model) }
    var llmBaseUrl by remember(initial) { mutableStateOf(initial.llmBaseUrl) }
    var apiKey by remember(initial) { mutableStateOf(initial.apiKey) }
    var voiceProvider by remember(initial) { mutableStateOf(initial.voiceProvider) }
    var selfName by remember(initial) { mutableStateOf(initial.selfEntityName) }

    fun buildCompletedSettings(): ClientSettings = initial.copy(
        serverUrl = serverUrl,
        model = model,
        llmBaseUrl = llmBaseUrl,
        apiKey = apiKey,
        voiceProvider = voiceProvider,
        selfEntityName = selfName.trim(),
        onboardingCompleted = true,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = ZehnSpacing.screenHorizontal, vertical = ZehnSpacing.xl),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Top progress dots & Skip action
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.xs + 2.dp)) {
                repeat(totalSteps) { idx ->
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (idx == step) 26.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (idx <= step) colors.primary else colors.surfaceContainerHighest,
                            ),
                    )
                }
            }
            TextButton(
                onClick = onSkip,
                modifier = Modifier.defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
            ) {
                Text("رد کردن", color = semantic.mutedText)
            }
        }

        // Animated step body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = ZehnSpacing.lg),
        ) {
            AnimatedContent(targetState = step, label = "onboarding_step") { currentStep ->
                when (currentStep) {
                    0 -> WelcomeStep()
                    1 -> ChooseAiProviderStep(
                        serverUrl = serverUrl,
                        model = model,
                        llmBaseUrl = llmBaseUrl,
                        apiKey = apiKey,
                        onServerUrlChange = { serverUrl = it },
                        onSelectPreset = { m, url ->
                            model = m
                            llmBaseUrl = url
                        },
                        onApiKeyChange = { apiKey = it },
                    )
                    2 -> ChooseVoiceProviderStep(
                        selected = voiceProvider,
                        onSelect = { voiceProvider = it },
                    )
                    3 -> SelfEntityStep(
                        selfName = selfName,
                        onSelfNameChange = { selfName = it },
                    )
                    else -> ReadyStep(
                        model = model,
                        voiceProvider = voiceProvider,
                        selfName = selfName,
                    )
                }
            }
        }

        // Bottom Navigation Bar
        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
            if (step == totalSteps - 1) {
                Button(
                    onClick = { onFinish(buildCompletedSettings(), true) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = semantic.voiceAccent,
                        contentColor = semantic.onVoiceAccent,
                    ),
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(ZehnSpacing.sm))
                    Text("تست اولین ضبط صوتی و شروع")
                }
                OutlinedButton(
                    onClick = { onFinish(buildCompletedSettings(), false) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(ZehnSpacing.xs))
                    Text("ورود مستقیم به ذهن")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(ZehnSpacing.xs))
                            Text("قبلی")
                        }
                    }
                    Button(
                        onClick = { step += 1 },
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        Text("ادامه (${(step + 1).toPersianDigits()}/${totalSteps.toPersianDigits()})")
                        Spacer(Modifier.width(ZehnSpacing.xs))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xl)) {
        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm)) {
            Text(
                text = "به ذهن خوش آمدید",
                style = MaterialTheme.typography.displaySmall,
                color = colors.onBackground,
            )
            Text(
                text = "سیستم مدیریت واقعیت شخصی — جایی که با صدای خودتان صحبت می‌کنید، هوش مصنوعی صرفاً پیشنهاد می‌دهد و موتور واقعیت حقیقت تاییدشدهٔ شما را با تاریخچه و منبع نگه می‌دارد.",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md)) {
            OnboardingFeatureTile(
                icon = Icons.Rounded.Mic,
                accent = semantic.voiceAccent,
                title = "ثبت سریع صوتی با پیش‌نمایش",
                body = "حرف بزنید، متن را قبل از ثبت بازبینی کنید و با یک لمس در ذهن ثبت کنید.",
            )
            OnboardingFeatureTile(
                icon = Icons.Rounded.Security,
                accent = semantic.truthAccent,
                title = "محافظت‌شده توسط Semantic Firewall",
                body = "هیچ مدل هوش مصنوعی‌ای بی‌اجازه واقعیت شما را تغییر نمی‌دهد؛ همه چیز قابل ردیابی است.",
            )
            OnboardingFeatureTile(
                icon = Icons.Rounded.AccountTree,
                accent = colors.primary,
                title = "نقشهٔ تعاملی ذهن شما",
                body = "افراد، مکان‌ها، پروژه‌ها و روابطتان در طول زمان به شکل یک گراف زنده شکل می‌گیرند.",
            )
        }
    }
}

@Composable
private fun ChooseAiProviderStep(
    serverUrl: String,
    model: String,
    llmBaseUrl: String,
    apiKey: String,
    onServerUrlChange: (String) -> Unit,
    onSelectPreset: (String, String) -> Unit,
    onApiKeyChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs)) {
            Text(
                text = "موتور هوش مصنوعی",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
            )
            Text(
                text = "مدل استخراج حقایق را انتخاب کنید (هر زمان از تنظیمات قابل تغییر است).",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }

        SelectableOptionCard(
            selected = model == "gemma3:4b" && llmBaseUrl.contains("11434"),
            title = "Ollama محلی · gemma3:4b",
            subtitle = "کاملاً آفلاین روی لپ‌تاپ · سریع و خصوصی (پیش‌فرض پایان‌نامه)",
            badge = "محلی",
            onClick = { onSelectPreset("gemma3:4b", ClientSettings.DEFAULT_LLM_BASE_URL) },
        )
        SelectableOptionCard(
            selected = model == ClientSettings.GEMINI_FLASH_MODEL && llmBaseUrl.contains("googleapis.com"),
            title = "Google Gemini 2.5 Flash",
            subtitle = "سرعت بسیار بالا (~۱ ثانیه) و درک عالی زبان فارسی بدون نیاز به GPU محلی",
            badge = "ابری",
            onClick = { onSelectPreset(ClientSettings.GEMINI_FLASH_MODEL, ClientSettings.GEMINI_OPENAI_BASE_URL) },
        )
        SelectableOptionCard(
            selected = model == "qwen3:4b" && llmBaseUrl.contains("11434"),
            title = "Ollama محلی · qwen3:4b",
            subtitle = "دقت بسیار بالا و کمترین توهم در مدل‌های محلی",
            badge = "محلی",
            onClick = { onSelectPreset("qwen3:4b", ClientSettings.DEFAULT_LLM_BASE_URL) },
        )

        OutlinedTextField(
            value = serverUrl,
            onValueChange = onServerUrlChange,
            singleLine = true,
            label = { Text("آدرس سرور ذهن") },
            modifier = Modifier.fillMaxWidth(),
        )

        if (llmBaseUrl.contains("googleapis.com")) {
            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                singleLine = true,
                label = { Text("کلید Gemini API (یا خالی برای کلید سرور)") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ChooseVoiceProviderStep(
    selected: String,
    onSelect: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.md)) {
        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs)) {
            Text(
                text = "موتور تبدیل گفتار به متن",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
            )
            Text(
                text = "بهترین گزینه برای زبان فارسی را انتخاب کنید.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }

        SelectableOptionCard(
            selected = selected == ClientSettings.VOICE_PROVIDER_ANDROID,
            title = "تشخیص گفتار بومی سامسونگ / اندروید",
            subtitle = "بالاترین دقت فارسی و کمترین تأخیر مستقیم روی گوشی شما",
            badge = "پیشنهادی فارسی ★",
            onClick = { onSelect(ClientSettings.VOICE_PROVIDER_ANDROID) },
        )
        SelectableOptionCard(
            selected = selected == ClientSettings.VOICE_PROVIDER_AUTO,
            title = "حالت خودکار (Auto)",
            subtitle = "Gemini ابری ← Whisper لوکال ← گفتار بومی اندروید",
            badge = "هوشمند",
            onClick = { onSelect(ClientSettings.VOICE_PROVIDER_AUTO) },
        )
        SelectableOptionCard(
            selected = selected == ClientSettings.VOICE_PROVIDER_WHISPER,
            title = "Whisper لوکال (آفلاین)",
            subtitle = "کاملاً آفلاین روی سرور با faster-whisper و کاهش نویز DSP",
            badge = "آفلاین",
            onClick = { onSelect(ClientSettings.VOICE_PROVIDER_WHISPER) },
        )
        SelectableOptionCard(
            selected = selected == ClientSettings.VOICE_PROVIDER_GEMINI,
            title = "Gemini Audio (ابری)",
            subtitle = "تشخیص دوزبانهٔ فارسی/انگلیسی با درک عالی اصطلاحات ترکیبی",
            badge = "ابری",
            onClick = { onSelect(ClientSettings.VOICE_PROVIDER_GEMINI) },
        )
    }
}

@Composable
private fun SelfEntityStep(
    selfName: String,
    onSelfNameChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg)) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = colors.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs)) {
            Text(
                text = "هویت شما (Self Entity)",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
            )
            Text(
                text = "وقتی می‌گویید «من»، «خودم» یا «امروز درس خوندم»، ذهن باید بداند این موجودیت متعلق به کیست.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }

        OutlinedTextField(
            value = selfName,
            onValueChange = onSelfNameChange,
            singleLine = true,
            label = { Text("نام شما (مثلاً: مهرسان)") },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ReadyStep(
    model: String,
    voiceProvider: String,
    selfName: String,
) {
    val colors = MaterialTheme.colorScheme
    val semantic = ZehnTheme.semantic
    Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.lg)) {
        Text(
            text = if (selfName.isNotBlank()) "آماده‌ای، $selfName!" else "ذهن آمادهٔ شروع است!",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onBackground,
        )
        Text(
            text = "همه چیز تنظیم شده است. همین الان می‌توانید اولین مشاهدهٔ صوتی خود را ثبت کنید.",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.padding(ZehnSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(ZehnSpacing.sm),
            ) {
                SummaryLine("موتور هوش مصنوعی", model)
                SummaryLine("موتور گفتار", voiceProviderDisplayName(voiceProvider))
                SummaryLine("هویت شخصی (Self)", selfName.ifBlank { "تنظیم‌نشده" })
                SummaryLine("حالت ثبت صوتی", "پیش‌نمایش پیش از ثبت (Git-style)")
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = semantic.truthContainer,
        ) {
            Text(
                text = "هر زمان می‌توانید این تنظیمات را از آیکون چرخ‌دنده در بالای صفحه تغییر دهید.",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.truthAccent,
                modifier = Modifier.padding(ZehnSpacing.md),
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = ZehnTheme.semantic.mutedText,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun OnboardingFeatureTile(
    icon: ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    title: String,
    body: String,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(ZehnSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(ZehnSpacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SelectableOptionCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    badge: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ZehnSpacing.minTouchTarget)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(ZehnSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(ZehnSpacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                )
                Surface(
                    shape = CircleShape,
                    color = if (selected) colors.primary else colors.surfaceContainerHigh,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = ZehnSpacing.sm, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.85f) else colors.onSurfaceVariant,
            )
        }
    }
}

@Preview(name = "Onboarding Dark (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun OnboardingDarkPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = true) {
            OnboardingScreen(
                initial = ClientSettings(),
                onFinish = { _, _ -> },
                onSkip = {},
            )
        }
    }
}

@Preview(name = "Onboarding Light (fa)", locale = "fa", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
private fun OnboardingLightPreview() {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ZehnTheme(darkTheme = false) {
            OnboardingScreen(
                initial = ClientSettings(),
                onFinish = { _, _ -> },
                onSkip = {},
            )
        }
    }
}

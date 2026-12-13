package dev.antigravity.fidokey.ui

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fidokey.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import java.util.Locale

enum class UiStyle(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int,
) {
    MIUIX("miuix", R.string.style_miuix_label, R.string.style_miuix_desc),
    MATERIAL("material", R.string.style_material_label, R.string.style_material_desc),
    ;

    companion object {
        fun fromId(id: String?): UiStyle = entries.firstOrNull { it.id == id } ?: MIUIX
    }
}

enum class AppLanguage(
    val id: String,
    val tag: String?,
    @StringRes val labelRes: Int,
) {
    SYSTEM("system", null, R.string.lang_system),
    ZH_TW("zh-TW", "zh-TW", R.string.lang_zh_tw),
    ZH_CN("zh-CN", "zh-CN", R.string.lang_zh_cn),
    EN("en", "en", R.string.lang_en),
    JA("ja", "ja", R.string.lang_ja),
    KO("ko", "ko", R.string.lang_ko),
    ES("es", "es", R.string.lang_es),
    FR("fr", "fr", R.string.lang_fr),
    DE("de", "de", R.string.lang_de),
    RU("ru", "ru", R.string.lang_ru),
    PT("pt", "pt", R.string.lang_pt),
    ;

    companion object {
        fun fromId(id: String?): AppLanguage = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

data class AppearanceConfig(
    val uiStyle: UiStyle = UiStyle.MIUIX,
    val liquidGlassNav: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
)

class AppearanceSettingsStore(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _configFlow = MutableStateFlow(load())
    val configFlow: StateFlow<AppearanceConfig> = _configFlow.asStateFlow()

    fun update(transform: (AppearanceConfig) -> AppearanceConfig) {
        val prev = _configFlow.value
        val next = transform(prev)
        prefs.edit()
            .putString(KEY_UI_STYLE, next.uiStyle.id)
            .putBoolean(KEY_LIQUID_GLASS, next.liquidGlassNav)
            .putString(KEY_LANGUAGE, next.language.id)
            .apply()
        _configFlow.value = next
        if (prev.language != next.language && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val lm = context.getSystemService(LocaleManager::class.java)
                lm.applicationLocales = if (next.language.tag == null) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList.forLanguageTags(next.language.tag)
                }
            }
        }
    }

    private fun load(): AppearanceConfig = AppearanceConfig(
        uiStyle = UiStyle.fromId(prefs.getString(KEY_UI_STYLE, UiStyle.MIUIX.id)),
        liquidGlassNav = prefs.getBoolean(KEY_LIQUID_GLASS, true),
        language = AppLanguage.fromId(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.id)),
    )

    companion object {
        private const val PREFS_NAME = "fidokey_prefs"
        private const val KEY_UI_STYLE = "ui_style"
        private const val KEY_LIQUID_GLASS = "liquid_glass_nav"
        private const val KEY_LANGUAGE = "app_language"
    }
}

@Composable
fun ProvideAppLanguage(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val targetLocale = remember(language) {
        language.tag?.let { Locale.forLanguageTag(it) }
    }
    if (targetLocale == null) {
        content()
        return
    }
    val localizedConfig = remember(baseConfig, targetLocale) {
        Configuration(baseConfig).apply {
            setLocale(targetLocale)
        }
    }
    val activityResultOwner = LocalActivityResultRegistryOwner.current
    val backDispatcherOwner = LocalOnBackPressedDispatcherOwner.current
    val localizedContext = remember(baseContext, localizedConfig) {
        baseContext.createConfigurationContext(localizedConfig)
    }
    val provided = buildList {
        add(LocalContext provides localizedContext)
        add(LocalConfiguration provides localizedConfig)
        if (activityResultOwner != null) add(LocalActivityResultRegistryOwner provides activityResultOwner)
        if (backDispatcherOwner != null) add(LocalOnBackPressedDispatcherOwner provides backDispatcherOwner)
    }
    CompositionLocalProvider(
        *provided.toTypedArray(),
        content = content,
    )
}

data class FidoStyleTokens(
    val uiStyle: UiStyle,
    val isDark: Boolean,
    val cardRadius: Dp,
    val cardContainer: Color,
    val activeCardContainer: Color,
    val cardBorder: Color,
    val accent: Color,
)

val LocalFidoStyle = staticCompositionLocalOf {
    FidoStyleTokens(
        uiStyle = UiStyle.MIUIX,
        isDark = true,
        cardRadius = 18.dp,
        cardContainer = Color(0xFF1C1C1E),
        activeCardContainer = Color(0xFF10284D),
        cardBorder = Color(0x18FFFFFF),
        accent = Color(0xFF3482FF),
    )
}

@Composable
fun FidoTheme(
    uiStyle: UiStyle,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current

    if (uiStyle == UiStyle.MIUIX) {
        val controller = remember { ThemeController(ColorSchemeMode.System) }
        MiuixTheme(controller = controller) {
            val mColors = MiuixTheme.colorScheme
            val syncedMaterial = remember(darkTheme, mColors) {
                if (darkTheme) {
                    darkColorScheme(
                        primary = mColors.primary,
                        onPrimary = mColors.onPrimary,
                        primaryContainer = mColors.primaryContainer,
                        onPrimaryContainer = mColors.onPrimaryContainer,
                        secondary = mColors.secondary,
                        onSecondary = mColors.onSecondary,
                        background = mColors.surface,
                        onBackground = mColors.onBackground,
                        surface = mColors.surface,
                        onSurface = mColors.onSurface,
                        surfaceVariant = mColors.surfaceContainer,
                        onSurfaceVariant = mColors.onSurfaceVariantSummary,
                        outline = mColors.outline,
                        error = mColors.error,
                        onError = mColors.onError,
                    )
                } else {
                    lightColorScheme(
                        primary = mColors.primary,
                        onPrimary = mColors.onPrimary,
                        primaryContainer = mColors.primaryContainer,
                        onPrimaryContainer = mColors.onPrimaryContainer,
                        secondary = mColors.secondary,
                        onSecondary = mColors.onSecondary,
                        background = mColors.surface,
                        onBackground = mColors.onBackground,
                        surface = mColors.surface,
                        onSurface = mColors.onSurface,
                        surfaceVariant = mColors.surfaceContainer,
                        onSurfaceVariant = mColors.onSurfaceVariantSummary,
                        outline = mColors.outline,
                        error = mColors.error,
                        onError = mColors.onError,
                    )
                }
            }
            val tokens = remember(darkTheme, mColors) {
                FidoStyleTokens(
                    uiStyle = UiStyle.MIUIX,
                    isDark = darkTheme,
                    cardRadius = 18.dp,
                    cardContainer = mColors.surfaceContainer,
                    activeCardContainer = mColors.primaryContainer,
                    cardBorder = Color.Transparent,
                    accent = mColors.primary,
                )
            }
            CompositionLocalProvider(LocalFidoStyle provides tokens) {
                MaterialTheme(colorScheme = syncedMaterial, content = content)
            }
        }
        return
    }

    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (darkTheme) darkColorScheme() else lightColorScheme()
    }
    val tokens = remember(darkTheme, colorScheme) {
        FidoStyleTokens(
            uiStyle = UiStyle.MATERIAL,
            isDark = darkTheme,
            cardRadius = 16.dp,
            cardContainer = colorScheme.surfaceVariant,
            activeCardContainer = colorScheme.primaryContainer,
            cardBorder = Color.Transparent,
            accent = colorScheme.primary,
        )
    }
    CompositionLocalProvider(LocalFidoStyle provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}

@Composable
fun FidoCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalFidoStyle.current
    val shape = RoundedCornerShape(style.cardRadius)
    val container = if (highlighted) style.activeCardContainer else style.cardContainer
    val border = if (style.cardBorder != Color.Transparent) BorderStroke(0.5.dp, style.cardBorder) else null
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = container),
            border = border,
            content = content,
        )
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = container),
            border = border,
            content = content,
        )
    }
}

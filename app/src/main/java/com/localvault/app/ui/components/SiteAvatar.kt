package com.localvault.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localvault.app.ui.theme.VaultTheme
import java.util.Locale
import kotlin.math.abs

data class BrandStyle(
    val background: Color,
    val foreground: Color,
    val label: String,
    val knownPackages: List<String> = emptyList()
)

/**
 * 完全オフラインでサイト／アプリのアイコンを解決するリゾルバー。
 * 1. 端末にインストール済みアプリがあれば PackageManager から本物のアプリアイコンを取得
 * 2. 未インストールの主要サイトは汎用モノグラム＋ブランドカラーで描画
 * 3. その他サイトはドメインハッシュから一貫したカラー＋モノグラムを描画
 * ※ モノクロ設定 ON 時は本物アイコンにも彩度0フィルターを自動適用
 */
object BrandIconResolver {
    private val iconCache = LruCache<String, Bitmap>(64)

    private val knownBrands: List<Pair<String, BrandStyle>> = listOf(
        "amazon" to BrandStyle(
            Color(0xFFFF9900), Color(0xFF111111), "a",
            listOf("com.amazon.mShop.android.shopping", "jp.co.amazon.mShop.android.shopping")
        ),
        "rakuten" to BrandStyle(
            Color(0xFFBF0000), Color.White, "R",
            listOf("jp.co.rakuten.android", "jp.co.rakuten.pay")
        ),
        "github" to BrandStyle(
            Color(0xFF24292F), Color.White, "GH",
            listOf("com.github.android")
        ),
        "google" to BrandStyle(
            Color(0xFF4285F4), Color.White, "G",
            listOf("com.google.android.googlequicksearchbox")
        ),
        "gmail" to BrandStyle(
            Color(0xFFEA4335), Color.White, "M",
            listOf("com.google.android.gm")
        ),
        "youtube" to BrandStyle(
            Color(0xFFFF0000), Color.White, "YT",
            listOf("com.google.android.youtube")
        ),
        "twitter" to BrandStyle(
            Color(0xFF111111), Color.White, "X",
            listOf("com.twitter.android")
        ),
        "x.com" to BrandStyle(
            Color(0xFF111111), Color.White, "X",
            listOf("com.twitter.android")
        ),
        "yahoo" to BrandStyle(
            Color(0xFFFF0033), Color.White, "Y!",
            listOf("jp.co.yahoo.android.yjtop", "jp.co.yahoo.android.ymail")
        ),
        "line" to BrandStyle(
            Color(0xFF06C755), Color.White, "LINE",
            listOf("jp.naver.line.android")
        ),
        "netflix" to BrandStyle(
            Color(0xFFE50914), Color.White, "N",
            listOf("com.netflix.mediaclient")
        ),
        "spotify" to BrandStyle(
            Color(0xFF1DB954), Color(0xFF0B0D11), "S",
            listOf("com.spotify.music")
        ),
        "instagram" to BrandStyle(
            Color(0xFFE1306C), Color.White, "IG",
            listOf("com.instagram.android")
        ),
        "facebook" to BrandStyle(
            Color(0xFF1877F2), Color.White, "f",
            listOf("com.facebook.katana")
        ),
        "discord" to BrandStyle(
            Color(0xFF5865F2), Color.White, "D",
            listOf("com.discord")
        ),
        "slack" to BrandStyle(
            Color(0xFF4A154B), Color.White, "#",
            listOf("com.Slack")
        ),
        "apple" to BrandStyle(Color(0xFF2C2C2E), Color.White, "A"),
        "icloud" to BrandStyle(Color(0xFF007AFF), Color.White, "iC"),
        "microsoft" to BrandStyle(Color(0xFF00A4EF), Color.White, "MS"),
        "mercari" to BrandStyle(
            Color(0xFFFF0211), Color.White, "M",
            listOf("com.kouzoh.mercari")
        ),
        "paypay" to BrandStyle(
            Color(0xFFFF0033), Color.White, "P",
            listOf("jp.ne.paypay.android.app")
        ),
        "nintendo" to BrandStyle(Color(0xFFE60012), Color.White, "N"),
        "sony" to BrandStyle(Color(0xFF003087), Color.White, "S"),
        "playstation" to BrandStyle(
            Color(0xFF003791), Color.White, "PS",
            listOf("com.scee.psxandroid")
        ),
        "openai" to BrandStyle(
            Color(0xFF10A37F), Color.White, "AI",
            listOf("com.openai.chatgpt")
        ),
        "chatgpt" to BrandStyle(
            Color(0xFF10A37F), Color.White, "AI",
            listOf("com.openai.chatgpt")
        ),
        "notion" to BrandStyle(
            Color(0xFF1F1F1F), Color.White, "N",
            listOf("notion.id")
        ),
        "dropbox" to BrandStyle(
            Color(0xFF0061FF), Color.White, "DB",
            listOf("com.dropbox.android")
        ),
        "adobe" to BrandStyle(Color(0xFFFF0000), Color.White, "Ae"),
        "steam" to BrandStyle(
            Color(0xFF1B2838), Color.White, "ST",
            listOf("com.valvesoftware.android.steam.community")
        ),
        "twitch" to BrandStyle(
            Color(0xFF9146FF), Color.White, "Tw",
            listOf("tv.twitch.android.app")
        ),
        "reddit" to BrandStyle(
            Color(0xFFFF4500), Color.White, "r/",
            listOf("com.reddit.frontpage")
        ),
        "linkedin" to BrandStyle(
            Color(0xFF0A66C2), Color.White, "in",
            listOf("com.linkedin.android")
        ),
        "tiktok" to BrandStyle(
            Color(0xFF111111), Color.White, "TT",
            listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")
        ),
        "sbi" to BrandStyle(Color(0xFF004098), Color.White, "SBI"),
        "smbc" to BrandStyle(Color(0xFF00873C), Color.White, "三井"),
        "mufg" to BrandStyle(Color(0xFFE60012), Color.White, "三菱"),
        "dmm" to BrandStyle(Color(0xFF1A1A1A), Color.White, "DMM"),
        "docomo" to BrandStyle(Color(0xFFCC0033), Color.White, "d"),
        "au.com" to BrandStyle(Color(0xFFEB5505), Color.White, "au"),
        "softbank" to BrandStyle(Color(0xFF8C8C8C), Color.White, "SB")
    )

    private val fallbackPalette = listOf(
        Color(0xFF3B82F6),
        Color(0xFF8B5CF6),
        Color(0xFFEC4899),
        Color(0xFF10B981),
        Color(0xFFF59E0B),
        Color(0xFF06B6D4),
        Color(0xFFEF4444),
        Color(0xFF6366F1)
    )

    fun resolve(title: String, domain: String): BrandStyle {
        val key = "${title.lowercase(Locale.ROOT)} ${domain.lowercase(Locale.ROOT)}"
        for ((keyword, style) in knownBrands) {
            if (key.contains(keyword)) return style
        }
        val seed = (domain.ifBlank { title }).lowercase(Locale.ROOT)
        val color = fallbackPalette[abs(seed.hashCode()) % fallbackPalette.size]
        val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString()
            ?: domain.trim().firstOrNull()?.uppercaseChar()?.toString()
            ?: "?"
        return BrandStyle(
            background = color,
            foreground = Color.White,
            label = initial
        )
    }

    /**
     * 端末内にインストール済みアプリがあればその本物のアプリアイコンを完全オフラインで取得する。
     */
    fun loadInstalledAppIcon(
        context: Context,
        explicitPackageName: String,
        style: BrandStyle
    ): Bitmap? {
        val candidates = buildList {
            if (explicitPackageName.isNotBlank() &&
                !explicitPackageName.contains("chrome", ignoreCase = true) &&
                !explicitPackageName.contains("browser", ignoreCase = true) &&
                !explicitPackageName.contains("firefox", ignoreCase = true)
            ) {
                add(explicitPackageName)
            }
            addAll(style.knownPackages)
        }

        val pm = context.packageManager
        for (pkg in candidates) {
            iconCache.get(pkg)?.let { return it }
            val drawable = runCatching { pm.getApplicationIcon(pkg) }.getOrNull() ?: continue
            val bmp = drawableToBitmap(drawable)
            iconCache.put(pkg, bmp)
            return bmp
        }
        return null
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}

@Composable
fun SiteAvatar(
    title: String,
    domain: String,
    isMonochrome: Boolean,
    size: Dp = 42.dp,
    packageName: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val style = remember(title, domain) { BrandIconResolver.resolve(title, domain) }
    val appBitmap = remember(title, domain, packageName) {
        BrandIconResolver.loadInstalledAppIcon(context, packageName, style)
    }

    val colors = VaultTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val monoFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    if (appBitmap != null) {
        // 端末内の本物のアプリアイコンを表示（モノクロ設定時は彩度0フィルター適用）
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .border(BorderStroke(1.dp, colors.borderStrong), shape)
        ) {
            Image(
                bitmap = appBitmap.asImageBitmap(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                colorFilter = if (isMonochrome) monoFilter else null,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val bgColor = if (isMonochrome) colors.surfaceElevated else style.background
    val fgColor = if (isMonochrome) colors.textPrimary else style.foreground
    val borderStroke = if (isMonochrome) {
        BorderStroke(1.dp, colors.borderStrong)
    } else {
        BorderStroke(1.dp, colors.border)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bgColor)
            .border(borderStroke, shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = style.label,
            color = fgColor,
            fontSize = if (style.label.length > 2) (size.value * 0.26f).sp else (size.value * 0.40f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

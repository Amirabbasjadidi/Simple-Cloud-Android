package io.github.amirabbasjadidi.simplecloud.ui.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.FontStyle as PlatformFontStyle
import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.amirabbasjadidi.simplecloud.R

/*
 * Fonts as on the web (app.css): Persian UI uses Vazirmatn only; English UI uses Fira Sans with
 * Vazirmatn for Persian text (file names), like the web's `unicode-range` fallback.
 * The web loads weights 400, 500-600 and 700; same here.
 */

private fun vazirmatn(weight: Int) =
    Font(R.font.vazirmatn, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Vazirmatn = FontFamily(vazirmatn(400), vazirmatn(500), vazirmatn(600), vazirmatn(700))

/** Fira Sans at one weight with Vazirmatn (same weight) as the fallback for Persian glyphs. */
private class FiraWithVazirmatn(override val weight: FontWeight, val res: Int) :
    AndroidFont(FontLoadingStrategy.Blocking, Loader, FontVariation.Settings()) {
    override val style = FontStyle.Normal

    object Loader : TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface? {
            font as FiraWithVazirmatn
            // shortcut: Android 8-9 have no custom fallback API; Persian glyphs use the system font there.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ResourcesCompat.getFont(context, font.res)
            val w = font.weight.weight
            val fira = android.graphics.fonts.Font.Builder(context.resources, font.res).build()
            val vazir = android.graphics.fonts.Font.Builder(context.resources, R.font.vazirmatn)
                .setWeight(w).setFontVariationSettings("'wght' $w").build()
            return Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(fira).build())
                .addCustomFallback(android.graphics.fonts.FontFamily.Builder(vazir).build())
                .setStyle(PlatformFontStyle(w, PlatformFontStyle.FONT_SLANT_UPRIGHT))
                .build()
        }

        override suspend fun awaitLoad(context: Context, font: AndroidFont) = loadBlocking(context, font)
    }
}

val FiraSans = FontFamily(
    FiraWithVazirmatn(FontWeight.Normal, R.font.fira_sans_regular),
    FiraWithVazirmatn(FontWeight.Medium, R.font.fira_sans_semibold), // the web maps 500-600 to SemiBold
    FiraWithVazirmatn(FontWeight.SemiBold, R.font.fira_sans_semibold),
    FiraWithVazirmatn(FontWeight.Bold, R.font.fira_sans_bold),
)

/** Text sizes from app.css (`--text-xs` … `--text-xl`); body line height 1.6, headings 1.3. */
fun typography(family: FontFamily): Typography {
    fun style(size: Int, weight: FontWeight, lineHeight: Double) =
        TextStyle(fontFamily = family, fontSize = size.sp, fontWeight = weight, lineHeight = lineHeight.em)
    return Typography(
        headlineSmall = style(24, FontWeight.Bold, 1.3),   // h1
        titleLarge = style(20, FontWeight.Bold, 1.3),      // h2, breadcrumbs
        titleMedium = style(16, FontWeight.Bold, 1.3),     // h3, top bar brand
        titleSmall = style(14, FontWeight.SemiBold, 1.4),  // item names
        bodyLarge = style(16, FontWeight.Normal, 1.6),     // body
        bodyMedium = style(14, FontWeight.Normal, 1.6),    // hints
        bodySmall = style(13, FontWeight.Normal, 1.6),
        labelLarge = style(14, FontWeight.SemiBold, 1.2),  // buttons
        labelMedium = style(14, FontWeight.Medium, 1.3),   // form labels, nav links
        labelSmall = style(13, FontWeight.SemiBold, 1.3),  // badges
    )
}

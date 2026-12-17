
package com.raju.bassplayer

import android.graphics.Color

data class Skin(
    val name: String,
    val bg: Int,
    val card: Int,
    val text: Int,
    val sub: Int,
    val accent: Int
)

private fun hex(s: String): Int = Color.parseColor(s)

val SKINS = listOf(
    Skin("Ocean", hex("#14181A"), hex("#1F272A"), hex("#FFFFFF"), hex("#93A09D"), hex("#35C4CF")),
    Skin("Sunset", hex("#1E1412"), hex("#2D1D19"), hex("#FFF3EC"), hex("#B59A90"), hex("#FF8A4C")),
    Skin("Purple Night", hex("#15111F"), hex("#211B33"), hex("#F1ECFF"), hex("#9C93B8"), hex("#B388FF")),
    Skin("AMOLED", hex("#000000"), hex("#141414"), hex("#FFFFFF"), hex("#8A8A8A"), hex("#00E676")),
    Skin("Light", hex("#F3EFE8"), hex("#FFFFFF"), hex("#1D1B19"), hex("#6F6A62"), hex("#0E7C86")),

    Skin("Neon Blue", hex("#080F20"), hex("#111F3A"), hex("#F4F8FF"), hex("#91A9CC"), hex("#00B7FF")),
    Skin("Gold Premium", hex("#110E08"), hex("#241C10"), hex("#FFF5DC"), hex("#B8A77F"), hex("#D4AF37")),
    Skin("Crimson Red", hex("#18090D"), hex("#2B1119"), hex("#FFF0F2"), hex("#B997A0"), hex("#FF3158")),
    Skin("Purple Glow", hex("#10091F"), hex("#24133D"), hex("#F8F0FF"), hex("#B29BCB"), hex("#C45CFF")),
    Skin("Emerald", hex("#071812"), hex("#10291F"), hex("#E8FFF2"), hex("#91B6A1"), hex("#00E68A")),
    Skin("Cyber Pink", hex("#190A18"), hex("#2B142B"), hex("#FFF0FC"), hex("#C39ABD"), hex("#FF45C8")),
    Skin("Ice Silver", hex("#101820"), hex("#202D38"), hex("#F2FAFF"), hex("#A2B4C0"), hex("#8BE9FF"))
)

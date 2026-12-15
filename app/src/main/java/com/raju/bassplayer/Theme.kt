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
    Skin("Light", hex("#F3EFE8"), hex("#FFFFFF"), hex("#1D1B19"), hex("#6F6A62"), hex("#0E7C86"))
)

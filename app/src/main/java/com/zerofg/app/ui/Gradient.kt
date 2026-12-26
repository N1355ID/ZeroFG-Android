package com.zerofg.app.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Brand gradient: yellowish light green to cyan-leaning dark green. */
val GreenLight = Color(0xFFD9F765)
val GreenMid = Color(0xFF3DDC84)
val GreenDeep = Color(0xFF0F9D8C)
val ZeroGradient = Brush.horizontalGradient(listOf(GreenLight, GreenMid, GreenDeep))

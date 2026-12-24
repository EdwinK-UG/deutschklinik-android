package com.deutschklinik.app

import androidx.compose.runtime.staticCompositionLocalOf

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("AppGraph missing") }

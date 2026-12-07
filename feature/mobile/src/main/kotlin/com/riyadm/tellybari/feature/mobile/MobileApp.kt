package com.riyadm.tellybari.feature.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riyadm.tellybari.core.designsystem.theme.Telly

/** Entry point of the phone/tablet interface. */
@Composable
fun MobileApp() {
    Box(Modifier.fillMaxSize().background(Telly.colors.background))
}

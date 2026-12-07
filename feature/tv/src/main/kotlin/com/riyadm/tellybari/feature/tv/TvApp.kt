package com.riyadm.tellybari.feature.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.riyadm.tellybari.core.designsystem.theme.Telly

/** Entry point of the 10-foot interface. */
@Composable
fun TvApp() {
    Box(Modifier.fillMaxSize().background(Telly.colors.background))
}

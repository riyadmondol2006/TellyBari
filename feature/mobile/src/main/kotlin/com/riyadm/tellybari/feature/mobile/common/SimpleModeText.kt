package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.runtime.Composable
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * True when Simple Mode makes the phone's main reading surfaces one type step larger than the theme's own Simple
 * Mode text size (Live TV card, channel rows, guide): channel names, programme titles and times. The theme already
 * makes all text 1.15× larger in Simple Mode; on a phone that alone was hardly visible (review 5). Not at very large
 * system font sizes (text scale [SIMPLE_LARGER_MAX_SCALE] and up: in Simple Mode, a system font size above 1.5), where
 * the text is already as large as these layouts can hold.
 */
@Composable
fun simpleModeLarger(): Boolean = Telly.simpleMode && textScale() < SIMPLE_LARGER_MAX_SCALE

/** See [simpleModeLarger]; the text scale from which the Live TV quick actions are compact, too. */
const val SIMPLE_LARGER_MAX_SCALE = 1.75f

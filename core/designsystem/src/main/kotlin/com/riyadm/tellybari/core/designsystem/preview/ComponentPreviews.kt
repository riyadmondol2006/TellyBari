package com.riyadm.tellybari.core.designsystem.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLogo
import com.riyadm.tellybari.core.designsystem.brand.TellyBariWordmark
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelLogoShape
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.FavoriteMark
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.NowPlayingIndicator
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.QualityBadge
import com.riyadm.tellybari.core.designsystem.component.SectionHeader
import com.riyadm.tellybari.core.designsystem.component.TellyBadge
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.model.AppSettings

// One @TellyPreviews (TV + phone width) per component or component family. Private: previews only.

@TellyPreviews
@Composable
private fun LiveBadgePreview() = TellyPreviewSurface { LiveBadge() }

@TellyPreviews
@Composable
private fun QualityBadgePreview() = TellyPreviewSurface {
    Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
        QualityBadge("1080p")
        QualityBadge("HD")
    }
}

@TellyPreviews
@Composable
private fun FavoriteMarkPreview() = TellyPreviewSurface { FavoriteMark() }

@TellyPreviews
@Composable
private fun NowPlayingIndicatorPreview() = TellyPreviewSurface { NowPlayingIndicator() }

@TellyPreviews
@Composable
private fun ChannelNumberBadgePreview() = TellyPreviewSurface {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ChannelNumberBadge(7)
        ChannelNumberBadge(1042, emphasized = true)
    }
}

@TellyPreviews
@Composable
private fun ProgramProgressBarPreview() = TellyPreviewSurface {
    ProgramProgressBar(0.4f, Modifier.width(320.dp))
}

@TellyPreviews
@Composable
private fun TellyBadgePreview() = TellyPreviewSurface {
    TellyBadge("Not 24/7", icon = TellyIcons.Clock)
}

@TellyPreviews
@Composable
private fun BadgesOverviewPreview() = TellyPreviewSurface { TellyGallery.Badges() }

@TellyPreviews
@Composable
private fun ButtonsPreview() = TellyPreviewSurface { TellyGallery.Buttons() }

@TellyPreviews
@Composable
private fun FilterChipsPreview() = TellyPreviewSurface { TellyGallery.Chips() }

@TellyPreviews
@Composable
private fun ListItemsPreview() = TellyPreviewSurface { TellyGallery.ListRows() }

@TellyPreviews
@Composable
private fun CardsPreview() = TellyPreviewSurface { TellyGallery.Cards() }

@TellyPreviews
@Composable
private fun ChannelLogoPreview() = TellyPreviewSurface {
    Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
        ChannelLogo(url = null, name = "Riverside News")
        ChannelLogo(url = null, name = "সপ্তক সংগীত", shape = ChannelLogoShape.Circle)
    }
}

@TellyPreviews
@Composable
private fun ChannelLogoFallbacksPreview() = TellyPreviewSurface { TellyGallery.Logos() }

@TellyPreviews
@Composable
private fun SectionHeaderPreview() = TellyPreviewSurface {
    SectionHeader("Favorites", supporting = "12 channels", modifier = Modifier.width(400.dp))
}

@TellyPreviews
@Composable
private fun LoadingIndicatorPreview() = TellyPreviewSurface { TellyLoadingIndicator(label = "Loading channels") }

@TellyPreviews
@Composable
private fun FeedbackPreview() = TellyPreviewSurface { TellyGallery.Feedback() }

@TellyPreviews
@Composable
private fun VideoScrimPreview() = TellyPreviewSurface { TellyGallery.ScrimOverVideo() }

@TellyPreviews
@Composable
private fun BrandPreview() = TellyPreviewSurface {
    Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
        TellyBariLogo()
        TellyBariWordmark()
        TellyBariLockup()
    }
}

@TellyPreviews
@Composable
private fun IconsPreview() = TellyPreviewSurface { TellyGallery.Icons() }

@TellyPreviews
@Composable
private fun SimpleModeHighContrastPreview() = TellyPreviewSurface(settings = AppSettings(simpleMode = true)) {
    TellyGallery.ListRows()
}

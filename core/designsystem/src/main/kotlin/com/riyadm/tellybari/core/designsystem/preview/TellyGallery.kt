package com.riyadm.tellybari.core.designsystem.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLockup
import com.riyadm.tellybari.core.designsystem.brand.TellyBariLogo
import com.riyadm.tellybari.core.designsystem.brand.TellyBariWordmark
import com.riyadm.tellybari.core.designsystem.component.ChannelLogo
import com.riyadm.tellybari.core.designsystem.component.ChannelLogoPlate
import com.riyadm.tellybari.core.designsystem.component.ChannelLogoShape
import com.riyadm.tellybari.core.designsystem.component.ChannelNumberBadge
import com.riyadm.tellybari.core.designsystem.component.ErrorPanel
import com.riyadm.tellybari.core.designsystem.component.FavoriteMark
import com.riyadm.tellybari.core.designsystem.component.LiveBadge
import com.riyadm.tellybari.core.designsystem.component.NowPlayingIndicator
import com.riyadm.tellybari.core.designsystem.component.ProgramProgressBar
import com.riyadm.tellybari.core.designsystem.component.QualityBadge
import com.riyadm.tellybari.core.designsystem.component.ScrimEdge
import com.riyadm.tellybari.core.designsystem.component.SectionHeader
import com.riyadm.tellybari.core.designsystem.component.TellyBadge
import com.riyadm.tellybari.core.designsystem.component.TellyBadgeTone
import com.riyadm.tellybari.core.designsystem.component.TellyButton
import com.riyadm.tellybari.core.designsystem.component.TellyButtonSize
import com.riyadm.tellybari.core.designsystem.component.TellyButtonStyle
import com.riyadm.tellybari.core.designsystem.component.TellyCard
import com.riyadm.tellybari.core.designsystem.component.TellyFilterChip
import com.riyadm.tellybari.core.designsystem.component.TellyIconButton
import com.riyadm.tellybari.core.designsystem.component.TellyListItem
import com.riyadm.tellybari.core.designsystem.component.TellyLoadingIndicator
import com.riyadm.tellybari.core.designsystem.component.VideoScrim
import com.riyadm.tellybari.core.designsystem.component.secondaryContentColor
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
import com.riyadm.tellybari.core.designsystem.theme.Telly

/**
 * Component showcase used by the @Preview functions and the screenshot tests. Sample names are fictional;
 * nothing here is shown to users.
 */
@OptIn(ExperimentalLayoutApi::class)
internal object TellyGallery {
    private val SampleChannels = listOf(
        "Riverside News",
        "নদী টিভি",
        "সপ্তক সংগীত",
        "ক্ষণিকা বাংলা",
        "Sunrise Kids",
        "24 Hours Weather",
        "Moonlight Movies",
        "",
    )

    @Composable
    fun Badges() {
        Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                LiveBadge()
                QualityBadge("1080p")
                QualityBadge("HD")
                FavoriteMark()
                NowPlayingIndicator()
                ChannelNumberBadge(7)
                ChannelNumberBadge(1042, emphasized = true)
                TellyBadge("Geo-blocked", icon = TellyIcons.Globe, tone = TellyBadgeTone.Warning)
                TellyBadge("Not 24/7", icon = TellyIcons.Clock)
                TellyBadge("New", tone = TellyBadgeTone.Accent)
            }
            Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
                ProgramProgressBar(0.4f)
                ProgramProgressBar(0.85f)
            }
        }
    }

    @Composable
    fun Buttons() {
        Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
            ) {
                TellyButton("Watch", onClick = {}, icon = TellyIcons.Play)
                TellyButton(
                    "Watch (focused)",
                    onClick = {},
                    icon = TellyIcons.Play,
                    interactionSource = rememberPreviewFocusedInteractionSource(),
                )
                TellyButton("Settings", onClick = {}, style = TellyButtonStyle.Secondary, icon = TellyIcons.Settings)
                TellyButton(
                    "Guide (focused)",
                    onClick = {},
                    style = TellyButtonStyle.Secondary,
                    interactionSource = rememberPreviewFocusedInteractionSource(),
                )
                TellyButton("Not now", onClick = {}, style = TellyButtonStyle.Quiet)
                TellyButton("Disabled", onClick = {}, enabled = false)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
            ) {
                TellyButton("Try again", onClick = {}, size = TellyButtonSize.Large, icon = TellyIcons.Refresh)
                TellyButton("Other channel", onClick = {}, size = TellyButtonSize.Large, style = TellyButtonStyle.Secondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg)) {
                TellyIconButton(TellyIcons.PreviousChannel, "Previous channel", onClick = {})
                TellyIconButton(
                    TellyIcons.Pause,
                    "Pause",
                    onClick = {},
                    interactionSource = rememberPreviewFocusedInteractionSource(),
                )
                TellyIconButton(TellyIcons.NextChannel, "Next channel", onClick = {})
                TellyIconButton(TellyIcons.Subtitles, "Subtitles", onClick = {}, selected = true)
                TellyIconButton(TellyIcons.AudioTrack, "Audio track", onClick = {})
            }
        }
    }

    @Composable
    fun Chips() {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            TellyFilterChip("All", selected = true, onClick = {}, count = 9412)
            TellyFilterChip("News", selected = false, onClick = {}, count = 812)
            TellyFilterChip(
                "Sports (focused)",
                selected = false,
                onClick = {},
                interactionSource = rememberPreviewFocusedInteractionSource(),
            )
            TellyFilterChip(
                "Kids (focused, selected)",
                selected = true,
                onClick = {},
                interactionSource = rememberPreviewFocusedInteractionSource(),
            )
            TellyFilterChip("Favorites", selected = false, onClick = {}, leadingIcon = TellyIcons.Star)
            TellyFilterChip("বাংলা", selected = false, onClick = {}, leadingIcon = TellyIcons.Language)
        }
    }

    @Composable
    fun ListRows() {
        Column(Modifier.width(if (Telly.isTv) 560.dp else 380.dp), verticalArrangement = Arrangement.spacedBy(Telly.spacing.xs)) {
            ChannelRow(number = 1, name = SampleChannels[0], supporting = "Rest")
            ChannelRow(number = 2, name = SampleChannels[1], supporting = "Focused", focused = true, live = true)
            ChannelRow(number = 3, name = SampleChannels[2], supporting = "Now playing", playing = true, favorite = true)
            ChannelRow(number = 4, name = SampleChannels[3], supporting = "Focused + now playing", focused = true, playing = true)
            TellyListItem(
                headline = "Category: News",
                supporting = "Selected",
                selected = true,
                onClick = {},
            )
            TellyListItem(
                headline = "Text size",
                supporting = "Large",
                onClick = {},
                trailing = {
                    Icon(TellyIcons.ChevronRight, contentDescription = null, tint = secondaryContentColor())
                },
            )
            TellyListItem(headline = "Unavailable channel", supporting = "Disabled", enabled = false, onClick = {})
        }
    }

    @Composable
    private fun ChannelRow(
        number: Int,
        name: String,
        supporting: String,
        focused: Boolean = false,
        playing: Boolean = false,
        live: Boolean = false,
        favorite: Boolean = false,
    ) {
        TellyListItem(
            headline = name,
            supporting = supporting,
            nowPlaying = playing,
            onClick = {},
            interactionSource = if (focused) rememberPreviewFocusedInteractionSource() else null,
            leading = {
                ChannelNumberBadge(number)
                ChannelLogo(url = null, name = name)
            },
            trailing = {
                if (live) LiveBadge()
                if (favorite) FavoriteMark()
            },
        )
    }

    @Composable
    fun Cards() {
        Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xl)) {
            SampleCard(SampleChannels[4], focused = false)
            SampleCard(SampleChannels[5], focused = true)
            SampleCard(SampleChannels[6], focused = false, selected = true)
        }
    }

    @Composable
    private fun SampleCard(name: String, focused: Boolean, selected: Boolean? = null) {
        TellyCard(
            onClick = {},
            selected = selected,
            interactionSource = if (focused) rememberPreviewFocusedInteractionSource() else null,
            modifier = Modifier.width(if (Telly.isTv) 200.dp else 150.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (Telly.isTv) 112.dp else 84.dp),
                contentAlignment = Alignment.Center,
            ) {
                ChannelLogo(url = null, name = name, size = if (Telly.isTv) 72.dp else 56.dp)
            }
            Column(Modifier.padding(Telly.spacing.md)) {
                Text(name, style = Telly.type.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (selected == true) "Selected" else if (focused) "Focused" else "Rest",
                    style = Telly.type.caption,
                    color = secondaryContentColor(),
                )
            }
        }
    }

    @Composable
    fun Logos() {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
        ) {
            SampleChannels.forEach { ChannelLogo(url = null, name = it) }
            ChannelLogo(url = null, name = SampleChannels[1], shape = ChannelLogoShape.Circle)
            ChannelLogo(url = "content://media/logo.png", name = SampleChannels[0], plate = ChannelLogoPlate.Light)
        }
    }

    @Composable
    fun Headers() {
        Column(Modifier.width(if (Telly.isTv) 560.dp else 380.dp)) {
            SectionHeader("Favorites", supporting = "12 channels")
            SectionHeader("প্রিয় চ্যানেল", trailing = {
                Text("12", style = Telly.type.number, color = Telly.colors.textSecondary)
            })
        }
    }

    @Composable
    fun Feedback() {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.lg),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TellyLoadingIndicator()
            TellyLoadingIndicator(label = "Loading channels")
            ErrorPanel(
                title = "This channel is not working right now",
                message = "The stream did not start. It may be offline or blocked in your region.",
                primaryActionLabel = "Try again",
                onPrimaryAction = {},
                secondaryActionLabel = "Next channel",
                onSecondaryAction = {},
                requestInitialFocus = false,
                modifier = Modifier.width(if (Telly.isTv) 560.dp else 340.dp),
            )
        }
    }

    /** Text over the worst case for overlays: a bright, high-detail test pattern standing in for video. */
    @Composable
    fun ScrimOverVideo() {
        Box(Modifier.width(if (Telly.isTv) 640.dp else 360.dp).height(if (Telly.isTv) 300.dp else 220.dp)) {
            TestPattern(Modifier.fillMaxSize())
            VideoScrim(
                ScrimEdge.Bottom,
                Modifier
                    .fillMaxWidth()
                    .height(if (Telly.isTv) 200.dp else 150.dp)
                    .align(Alignment.BottomCenter),
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(Telly.spacing.lg),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md)) {
                    ChannelNumberBadge(12, emphasized = true)
                    Text(SampleChannels[0], style = Telly.type.title, color = Telly.colors.textPrimary)
                    LiveBadge()
                }
                Text("Secondary text stays readable on white", style = Telly.type.caption, color = Telly.colors.textSecondary)
            }
        }
    }

    @Composable
    private fun TestPattern(modifier: Modifier) {
        val bars = listOf(
            Color(0xFFFFFFFF),
            Color(0xFFFFFF00),
            Color(0xFF00FFFF),
            Color(0xFF00FF00),
            Color(0xFFFF00FF),
            Color(0xFFFFFFFF),
        )
        Canvas(modifier) {
            val w = size.width / bars.size
            bars.forEachIndexed { i, color ->
                drawRect(color, topLeft = Offset(i * w, 0f), size = Size(w + 1f, size.height))
            }
        }
    }

    @Composable
    fun Brand() {
        Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.xl)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Telly.spacing.xl), verticalAlignment = Alignment.CenterVertically) {
                TellyBariLogo(height = 72.dp)
                TellyBariLogo(height = 48.dp)
                TellyBariLogo(height = 24.dp)
                TellyBariWordmark(height = 40.dp)
            }
            TellyBariLockup(height = if (Telly.isTv) 64.dp else 48.dp)
        }
    }

    @Composable
    fun Icons() {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Telly.spacing.md),
            verticalArrangement = Arrangement.spacedBy(Telly.spacing.md),
        ) {
            TellyIcons.all.forEach { (name, vector) ->
                Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(vector, contentDescription = name, modifier = Modifier.size(if (Telly.isTv) 32.dp else 24.dp))
                    Text(
                        name,
                        style = Telly.type.label.copy(letterSpacing = Telly.type.caption.letterSpacing),
                        color = Telly.colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    /** Everything, for a single overview render. */
    @Composable
    fun All() {
        Column(verticalArrangement = Arrangement.spacedBy(Telly.spacing.xxl)) {
            Brand()
            Badges()
            Buttons()
            Chips()
            ListRows()
            Cards()
            Logos()
            Headers()
            Feedback()
            ScrimOverVideo()
        }
    }
}

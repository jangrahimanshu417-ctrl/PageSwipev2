package com.pageswipe.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// v2.8.2 "Comfort ↔ Adventure": how much of each new batch follows the Reading DNA and how much
// is well-rated wildcards from other genres. A slim brass pill that opens into a slider.
// ---------------------------------------------------------------------------

object DiscoveryMixText {
    /** The saved share in 0..1; a NaN or infinite value (old or hand-edited backup) falls back to the default. */
    fun safeAdventure(adventure: Float): Float =
        if (adventure.isNaN() || adventure.isInfinite()) SupplyLogic.DEFAULT_ADVENTURE else adventure.coerceIn(0f, 1f)

    fun comfortPercent(adventure: Float): Int = 100 - adventurePercent(adventure)

    fun adventurePercent(adventure: Float): Int = (safeAdventure(adventure) * 100f).roundToInt()

    fun summary(adventure: Float): String =
        "${comfortPercent(adventure)}% like the books you love · ${adventurePercent(adventure)}% wildcards"

    fun toast(adventure: Float): String =
        "Mix set to ${comfortPercent(adventure)}% your Reading DNA and ${adventurePercent(adventure)}% adventure. Your next picks are reshuffled."
}

/** Five brass dots: filled = comfort. */
@Composable
private fun MixDots(palette: ThemePalette, adventure: Float) {
    val filled = ((1f - DiscoveryMixText.safeAdventure(adventure)) * 5f).roundToInt().coerceIn(0, 5)
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 5) {
            val on = i < filled
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (on) palette.accentGold else palette.accentGold.copy(alpha = 0.0f))
                    .border(1.dp, palette.accentGold.copy(alpha = if (on) 1f else 0.6f), CircleShape)
            )
        }
    }
}

@Composable
private fun MixSlider(
    palette: ThemePalette,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = 0f..1f,
        steps = 9,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = palette.accentGold,
            activeTrackColor = palette.accentGold,
            inactiveTrackColor = palette.accentGold.copy(alpha = 0.22f),
            activeTickColor = palette.onAccent.copy(alpha = 0.35f),
            inactiveTickColor = palette.accentGold.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * The compact control at the top of For You and Matchmaker: "Comfort ••••○ Adventure", tapping opens the slider.
 * [onChange] is called once the finger lifts.
 */
@Composable
fun ComfortAdventurePill(
    palette: ThemePalette,
    adventure: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    calmMotion: Boolean = false
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by remember(adventure) { mutableFloatStateOf(DiscoveryMixText.safeAdventure(adventure)) }
    val shape = RoundedCornerShape(18.dp)
    val roomChip = LocalRoomEffects.current.isRoom
    // v3.6.4: the closed pill (now 40dp) keeps a 48dp touch target: the space around it opens it too.
    val edgeTouch = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .widthIn(max = 520.dp)
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = edgeTouch,
                indication = null,
                enabled = !open,
                role = Role.Button,
                onClickLabel = "Change the discovery mix"
            ) { open = true }
            .clip(shape)
            .background(if (roomChip || open) palette.cardSurface.copy(alpha = 0.72f) else palette.cardSurface.copy(alpha = 0.0f))
            .border(1.dp, if (open) palette.accentGold.copy(alpha = 0.7f) else palette.hairline(0.38f), shape)
    ) {
        Row(
            modifier = Modifier
                .clickable(role = Role.Button, onClickLabel = if (open) "Close the discovery mix" else "Change the discovery mix") { open = !open }
                .then(if (open) Modifier.heightIn(min = 48.dp) else Modifier)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Comfort", fontSize = 11.sp, color = palette.primaryText.copy(alpha = 0.88f), maxLines = 1)
            Spacer(Modifier.width(7.dp))
            MixDots(palette = palette, adventure = draft)
            Spacer(Modifier.width(7.dp))
            Text("Adventure", fontSize = 11.sp, color = palette.primaryText.copy(alpha = 0.88f), maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Icon(
                if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = palette.accentGold,
                modifier = Modifier.size(16.dp)
            )
        }
        val body: @Composable () -> Unit = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    DiscoveryMixText.summary(draft),
                    fontFamily = FontFamily.Serif,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = palette.primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                MixSlider(
                    palette = palette,
                    value = draft,
                    onValueChange = { draft = it },
                    onValueChangeFinished = { onChange(draft) }
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("Comfort: books like yours", fontSize = 10.sp, color = palette.secondaryText, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("Adventure: new genres", fontSize = 10.sp, color = palette.secondaryText, maxLines = 1)
                }
                Text(
                    "Wildcards are well-rated books from genres beyond your Reading DNA. Changing the mix reshuffles your next picks.",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = palette.secondaryText
                )
            }
        }
        if (calmMotion) {
            if (open) body()
        } else {
            AnimatedVisibility(
                visible = open,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                body()
            }
        }
    }
}

/** The same control in the settings menu. */
@Composable
fun DiscoveryMixMenuBlock(
    palette: ThemePalette,
    adventure: Float,
    onChange: (Float) -> Unit
) {
    var draft by remember(adventure) { mutableFloatStateOf(DiscoveryMixText.safeAdventure(adventure)) }
    Column(
        modifier = Modifier
            .widthIn(min = 236.dp, max = 320.dp)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)
    ) {
        Text("Comfort ↔ Adventure", fontSize = 14.sp, color = palette.primaryText, fontWeight = FontWeight.SemiBold)
        Text(
            DiscoveryMixText.summary(draft),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = palette.secondaryText
        )
        MixSlider(
            palette = palette,
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onChange(draft) }
        )
    }
}

package com.example.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.StickerIconType
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ParchmentCream
import com.example.ui.theme.TimberDark

/**
 * Tactile glossy 3D circular medallion button for gameplay abilities, boosters, and title meta hubs.
 * Guarantees >= 48.dp touch targets, carved gold/oak bevel rim, specular sheen, optional progress ring,
 * notification dot, and charge badge.
 */
@Composable
internal fun CasualMedallionButton(
    @DrawableRes imageRes: Int,
    contentDescription: String,
    borderColor: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    enabled: Boolean = true,
    ringProgress: Float? = null,
    ringColor: Color = borderColor,
    showDot: Boolean = false,
    countBadge: Int? = null
) {
    val effectiveSize = if (size < 48.dp) 48.dp else size
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(effectiveSize + 2.dp)
                .offset(y = 2.dp)
                .clip(CircleShape)
                .background(TimberDark.copy(alpha = 0.88f))
        )

        Surface(
            shape = CircleShape,
            color = TimberDark,
            border = BorderStroke(
                width = 2.2.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        if (enabled) borderColor else borderColor.copy(alpha = 0.35f),
                        if (enabled) borderColor.copy(alpha = 0.65f) else Color(0x5524180D)
                    )
                )
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(effectiveSize)
                .clip(CircleShape)
                .semantics { this.contentDescription = contentDescription }
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = onClick
                )
                .testTag(tag)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Image(
                    painter = painterResource(id = imageRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (enabled) 1f else 0.42f)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(effectiveSize * 0.44f)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (enabled) 0.24f else 0.08f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                if (!enabled) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x55120A04))
                    )
                }

                if (ringProgress != null) {
                    CircularProgressIndicator(
                        progress = { ringProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.dp),
                        color = ringColor,
                        trackColor = Color.Black.copy(alpha = 0.32f),
                        strokeWidth = 3.dp
                    )
                }
            }
        }

        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 1.dp, y = (-1).dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(CrimsonAlert)
                    .border(1.6.dp, AmberGlow, CircleShape)
            )
        }

        if (countBadge != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 3.dp, y = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(TimberDark.copy(alpha = 0.92f))
                    .border(
                        width = 1.2.dp,
                        color = if (countBadge > 0) AmberGlow else Color(0x669C7042),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "$countBadge",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp
                    ),
                    color = if (countBadge > 0) ParchmentCream else ParchmentCream.copy(alpha = 0.45f)
                )
            }
        }
    }
}

/**
 * Non-interactive illustrated badge reserved for high-value focal assets:
 * HUD sheep counter, sticker album cards, pack reveal cards, and wolf defeat portrait.
 */
@Composable
internal fun CasualArtBadge(
    @DrawableRes imageRes: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    shape: Shape = CircleShape,
    borderColor: Color = AmberGlow,
    borderWidth: Dp = 1.8.dp,
    alpha: Float = 1f
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(TimberDark)
            .border(borderWidth, borderColor, shape)
    ) {
        Image(
            painter = painterResource(id = imageRes),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(alpha)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(size * 0.42f)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.22f * alpha), Color.Transparent)
                    )
                )
        )
    }
}

/**
 * Maps every Sticker Album card category to its cohesive stylized 3D casual illustration.
 */
@DrawableRes
internal fun stickerArtDrawable(type: StickerIconType): Int = when (type) {
    StickerIconType.SHEEP -> R.drawable.ui_btn_sheep_1797477553635
    StickerIconType.HORSE -> R.drawable.ui_btn_gallop_1797477552131
    StickerIconType.DOG -> R.drawable.ui_btn_bark_1797477550781
    StickerIconType.LANTERN -> R.drawable.ui_banner_pause_1797477578172
    StickerIconType.PINE -> R.drawable.ui_card_pine
    StickerIconType.SUNSET -> R.drawable.ui_banner_victory_1797477581479
    StickerIconType.WOLF -> R.drawable.ui_icon_wolf_1797477578179
    StickerIconType.HORN -> R.drawable.ui_btn_horn_1797477550773
    StickerIconType.CROWN -> R.drawable.ui_icon_brotherhood_1797477575900
}

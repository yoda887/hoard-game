package com.example.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

internal enum class BoardCrestType {
    NIGHT_MOON,
    VICTORY_CROWN,
    WOLF_ALERT,
    PAUSE_CAMP,
    EVENTS_TROPHY,
    ALBUM_STAR,
    BROTHERHOOD_SHIELD,
    PACK_GIFT
}

private val WoodOutlineDark = Color(0xFF3A1E0D)

// Native 3-slice dimensions of the illustrated carved wooden window (1200 x 593 trimmed):
// Top header slice: 1200 x 310 (top corners, moon crest, transparent niche cutout, blank wooden ribbon)
// Middle plank slice: 1200 x 150 (stretchable horizontal cedar planks + left/right timber rails)
// Bottom rail slice: 1200 x 133 (bottom timber rail + both bottom corner brackets & wooden pegs)
private const val FRAME_TOP_ASPECT = 1200f / 310f
private const val FRAME_BOT_ASPECT = 1200f / 133f

/**
 * Illustrated 3-slice carved alpine wooden message window built directly from the real art assets:
 * - `ui_wood_frame_top`: carved upper wooden border, corner pegs, top moon crest, transparent recessed
 *   illustration cutout, and blank arched wooden ribbon with swallowtail ends
 * - `ui_wood_frame_mid`: vertically stretchable warm cedar plank body with left/right timber rails
 * - `ui_wood_frame_bottom`: bottom wooden border with corner brackets & pegs (never distorted)
 * - Scenic illustration sits seamlessly behind the transparent cutout of `ui_wood_frame_top`
 * - Optional bespoke illustrated ribbon overlay (`ribbonArtRes`, e.g. `ui_wood_ribbon_night`) or crisp
 *   sculpted title text centered directly on the illustrated wooden ribbon
 */
@Composable
internal fun CarvedWoodBoard(
    title: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    @DrawableRes headerBannerRes: Int? = R.drawable.ui_wood_banner_night,
    @DrawableRes ribbonArtRes: Int? = null,
    crestType: BoardCrestType = BoardCrestType.NIGHT_MOON,
    compactHeader: Boolean = false,
    bannerTint: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit
) {
    val resolvedBannerRes = headerBannerRes ?: R.drawable.ui_wood_banner_night

    BoxWithConstraints(modifier = modifier) {
        val boardW = maxWidth
        val nativeTopH = boardW / FRAME_TOP_ASPECT
        val nativeBotH = boardW / FRAME_BOT_ASPECT

        // Preserve exact illustrated aspect ratio on message/defeat dialogs; gently cap on dense scrollable boards
        val topH = if (compactHeader) nativeTopH.coerceAtMost(112.dp) else nativeTopH.coerceAtMost(148.dp)
        val botH = if (compactHeader) nativeBotH.coerceAtMost(48.dp) else nativeBotH.coerceAtMost(64.dp)
        val sideInset = boardW * 0.088f

        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. TOP ILLUSTRATED HEADER SLICE (Scenic banner behind + Carved frame cutout & ribbon on top)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topH)
            ) {
                // Scenic alpine illustration tucked directly behind the transparent niche cutout
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = boardW * 0.048f,
                            end = boardW * 0.048f,
                            top = topH * 0.215f,
                            bottom = topH * 0.148f
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF3E2212))
                ) {
                    Image(
                        painter = painterResource(id = resolvedBannerRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.BottomCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (bannerTint != Color.Transparent) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(bannerTint)
                        )
                    }
                }

                // Real illustrated carved wooden top frame (overlaps scenic banner with crest, bevels & blank ribbon)
                Image(
                    painter = painterResource(id = R.drawable.ui_wood_frame_top),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )

                // Title on the arched wooden ribbon: bespoke illustrated ribbon art OR crisp sculpted text
                if (ribbonArtRes != null) {
                    Image(
                        painter = painterResource(id = ribbonArtRes),
                        contentDescription = title,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = topH * 0.565f)
                            .width(boardW * 0.525f)
                            .height(topH * 0.40f)
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = topH * 0.605f)
                            .width(boardW * 0.42f)
                            .height(topH * 0.24f)
                    ) {
                        val titleFontSize = if (compactHeader) 15.sp else 18.sp
                        val baseStyle = MaterialTheme.typography.titleLarge.copy(
                            fontSize = titleFontSize,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp
                        )
                        // Crisp carved dark-chocolate outline pass
                        Text(
                            text = title,
                            style = baseStyle.copy(
                                shadow = Shadow(
                                    color = Color(0xFF2C1005),
                                    offset = Offset(0f, 3f),
                                    blurRadius = 3f
                                )
                            ),
                            color = Color(0xFF421709),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.offset(x = 1.dp, y = 1.5.dp)
                        )
                        Text(
                            text = title,
                            style = baseStyle.copy(
                                shadow = Shadow(
                                    color = Color(0xEE2B1005),
                                    offset = Offset(0f, 2f),
                                    blurRadius = 2f
                                )
                            ),
                            color = accentColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 2. BODY + BOTTOM RAIL (Seamless 3-slice stretchable wooden plank wall + crisp bottom corners)
            Box(modifier = Modifier.fillMaxWidth()) {
                // Background layer: stretchable cedar plank middle + native-aspect bottom rail with corner pegs
                Column(modifier = Modifier.matchParentSize()) {
                    Image(
                        painter = painterResource(id = R.drawable.ui_wood_frame_mid),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    Image(
                        painter = painterResource(id = R.drawable.ui_wood_frame_bottom),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(botH)
                    )
                }

                // Scrollable foreground content cleanly inset from left/right timber rails & bottom border
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compactHeader) 8.dp else 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = sideInset,
                            end = sideInset,
                            top = if (compactHeader) 4.dp else 8.dp,
                            bottom = (botH * 0.54f).coerceAtLeast(22.dp)
                        )
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Glossy tactile pill button matching the honey-amber CTA button in the reference artwork:
 * - Soft outer drop shadow on carved wood
 * - Chunky 3D beveled bottom lip + dark carved contour
 * - Luminous 3-stop gradient with crisp glossy top specular highlight bar
 * - Always >= 48.dp touch target height
 */
@Composable
internal fun TactileGameButton(
    text: String,
    faceColor: Color,
    rimColor: Color,
    contentColor: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    compact: Boolean = false
) {
    val height = if (compact) 48.dp else 56.dp
    val cornerRadius = if (compact) 15.dp else 18.dp
    val topLight = lerp(faceColor, Color(0xFFFFF5B8), 0.38f)
    val bottomRich = lerp(faceColor, rimColor, 0.42f)

    Box(modifier = modifier) {
        // Soft drop shadow cast onto the wooden plank background
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height + 4.dp)
                .offset(y = 3.dp)
                .clip(RoundedCornerShape(cornerRadius + 2.dp))
                .background(Color(0x661C0D04))
        )

        // Chunky 3D lower bevel rim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(cornerRadius + 1.dp))
                .background(rimColor)
                .border(1.4.dp, WoodOutlineDark.copy(alpha = 0.72f), RoundedCornerShape(cornerRadius + 1.dp))
                .padding(bottom = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(
                        Brush.verticalGradient(
                            0.0f to topLight,
                            0.46f to faceColor,
                            1.0f to bottomRich
                        )
                    )
            ) {
                // Crisp glossy top inner specular strip
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .height(height * 0.30f)
                        .clip(RoundedCornerShape(cornerRadius))
                        .background(
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.48f),
                                1f to Color.Transparent
                            )
                        )
                )

                Button(
                    onClick = onClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = contentColor
                    ),
                    border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.34f)),
                    shape = RoundedCornerShape(cornerRadius),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(tag)
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(if (compact) 19.dp else 25.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = text,
                        style = if (compact) {
                            MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        } else {
                            MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 19.sp,
                                letterSpacing = 0.5.sp
                            )
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

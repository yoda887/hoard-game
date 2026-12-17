package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.model.HudSnapshot
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.MeadowDeep
import com.example.ui.theme.MeadowSage
import com.example.ui.theme.ShepherdDogCyanLight

@Composable
fun PastureMinimap(
    hud: HudSnapshot,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp
) {
    val desc = stringResource(R.string.cd_minimap)
    val aspect = hud.fieldAspectRatio.coerceIn(0.65f, 2.65f)
    val mapWidth = (height * aspect).coerceIn(52.dp, 136.dp)
    Canvas(
        modifier = modifier
            .width(mapWidth)
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .border(1.2.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp))
            .semantics { contentDescription = desc }
    ) {
        val w = this.size.width
        val h = this.size.height
        val inset = 4.dp.toPx()

        // 60% calm compressed dark floor framed to match the rectangular pasture proportions
        drawRect(color = MeadowDeep.copy(alpha = 0.84f))
        drawRect(
            color = MeadowSage.copy(alpha = 0.28f),
            topLeft = Offset(inset, inset),
            size = Size((w - inset * 2f).coerceAtLeast(1f), (h - inset * 2f).coerceAtLeast(1f))
        )

        // 30% corral structure with crisp golden gate-beacon border
        for (pen in hud.penBoxes) {
            val left = (pen.normX - pen.normHalfW) * w
            val top = (pen.normZ - pen.normHalfD) * h
            val pw = pen.normHalfW * 2f * w
            val ph = pen.normHalfD * 2f * h
            drawRect(
                color = Color(0x66C69C52),
                topLeft = Offset(left, top),
                size = Size(pw, ph)
            )
            drawRect(
                color = AmberGlow,
                topLeft = Offset(left, top),
                size = Size(pw, ph),
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        // Sheep: high-luminance bright dots with dark rim for crisp value separation
        for (s in hud.sheepDots) {
            val center = Offset(s.normX * w, s.normZ * h)
            val col = when {
                s.panicked -> Color(0xFFFF8A65)
                s.penned -> Color(0xFF9BE89E)
                else -> Color(0xFFFFFDF7)
            }
            drawCircle(
                color = Color(0xAA120D08),
                radius = 3.1.dp.toPx(),
                center = center
            )
            drawCircle(
                color = col,
                radius = 2.2.dp.toPx(),
                center = center
            )
        }

        // 10% Wolf alert: double-ringed target silhouette readable even in pure grayscale
        for (wolf in hud.wolfDots) {
            val center = Offset(wolf.normX * w, wolf.normZ * h)
            drawCircle(
                color = CrimsonAlert.copy(alpha = 0.36f),
                radius = 7.dp.toPx(),
                center = center
            )
            drawCircle(
                color = CrimsonAlert,
                radius = 4.4.dp.toPx(),
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawCircle(
                color = AmberGlow,
                radius = 2.0.dp.toPx(),
                center = center
            )
        }

        // Dog: cyan outer ring with bright core
        val dogPos = Offset(hud.dogNorm.x * w, hud.dogNorm.z * h)
        drawCircle(
            color = Color(0xBB0C181E),
            radius = 4.3.dp.toPx(),
            center = dogPos
        )
        drawCircle(
            color = ShepherdDogCyanLight,
            radius = 3.2.dp.toPx(),
            center = dogPos
        )
        drawCircle(
            color = Color.White,
            radius = 1.3.dp.toPx(),
            center = dogPos
        )

        // Shepherd: bold gold beacon with dark rim
        val shPos = Offset(hud.shepherdNorm.x * w, hud.shepherdNorm.z * h)
        drawCircle(
            color = Color(0xCC140E08),
            radius = 5.0.dp.toPx(),
            center = shPos
        )
        drawCircle(
            color = AmberGlow,
            radius = 3.6.dp.toPx(),
            center = shPos
        )
    }
}

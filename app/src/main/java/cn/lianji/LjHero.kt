package cn.lianji

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R

// 在 Today 中使用，日期与周频率由调用方提供。
@Composable
internal fun LianjiHero(dayLine: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color.Black)
    ) {
        val compact = maxWidth < 560.dp
        val separate = LocalDensity.current.fontScale > 1.3f || maxWidth < 300.dp
        val picture = if (compact) R.drawable.lj_hero_compact else R.drawable.lj_hero_wide
        val ratio = if (compact) 4f / 3f else 3f
        if (separate) {
            Column(Modifier.fillMaxWidth()) {
                BannerImage(picture, ratio)
                HeroLabel(dayLine, Modifier.fillMaxWidth())
            }
        } else {
            BannerImage(picture, ratio)
            val shade = if (compact) {
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.48f to Color.Transparent,
                    0.78f to Color.Black.copy(alpha = 0.82f),
                    1f to Color.Black
                )
            } else {
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.96f),
                    0.26f to Color.Black.copy(alpha = 0.74f),
                    0.41f to Color.Transparent
                )
            }
            Box(Modifier.matchParentSize().background(shade))
            HeroLabel(
                dayLine,
                Modifier.align(if (compact) Alignment.BottomStart else Alignment.CenterStart)
                    .fillMaxWidth(if (compact) 1f else 0.36f)
            )
        }
    }
}

@Composable
private fun BannerImage(picture: Int, ratio: Float) {
    Image(
        painter = painterResource(picture),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().aspectRatio(ratio)
    )
}

@Composable
private fun HeroLabel(dayLine: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            "今日训练",
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge, color = Color.White
        )
        Spacer(Modifier.height(4.dp))
        Text(dayLine, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFE6EBE9))
    }
}

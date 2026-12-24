package cn.lianji

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlin.math.ceil

/**
 * 根据当日未跳过处方动态估算总时长（分钟）。
 */
internal fun estimateMinutes(book: Book, lesson: Lesson): Int {
    val active = lesson.items.filter { !it.skip }
    if (active.isEmpty()) return 0
    var totalSeconds = 0
    active.forEachIndexed { idx, x ->
        val mode = book.moves[x.id]?.mode ?: Mode.BODY
        val workSec = when {
            x.limit > 0 -> x.limit
            mode.timed -> x.hi.coerceAtLeast(x.lo).coerceAtLeast(20)
            else -> (x.hi.coerceAtLeast(x.lo) * 4).coerceIn(20, 75)
        }
        val setRest = x.rest.coerceAtLeast(0)
        totalSeconds += x.sets * workSec + (x.sets - 1).coerceAtLeast(0) * setRest
        if (idx < active.lastIndex) totalSeconds += 60
    }
    return ceil(totalSeconds / 60.0).toInt().coerceAtLeast(1)
}

/**
 * 参考截图排版的今日训练主卡片：左侧深色主题渐变底晕 + 计划眉毛线 + 粗体标题 + 统计行 + 高亮开始按钮，
 * 右侧保留力量背影摄影与三条主题色斜向装饰条。
 */
@Composable
internal fun TodayHeroCard(
    eyebrow: String,
    title: String,
    estimatedMinutes: Int,
    exerciseCount: Int,
    totalSets: Int,
    canStart: Boolean,
    hasItems: Boolean,
    hero: HeroTheme,
    onStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(hero.deepBg)
    ) {
        val compact = maxWidth < 560.dp
        val picture = if (compact) R.drawable.lj_hero_compact else R.drawable.lj_hero_wide

        Box(Modifier.fillMaxWidth().heightIn(min = if (compact) 232.dp else 212.dp)) {
            Image(
                painter = painterResource(picture),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
                modifier = Modifier.matchParentSize()
            )

            // 左侧实色深底过渡到右侧清晰摄影
            val scrim = Brush.horizontalGradient(
                0f to hero.deepBg.copy(alpha = 0.96f),
                0.38f to hero.deepBg.copy(alpha = 0.88f),
                0.68f to hero.deepBg.copy(alpha = 0.42f),
                1f to Color.Black.copy(alpha = 0.16f)
            )
            Box(Modifier.matchParentSize().background(scrim))

            // 顶部与底部微压暗，确保文字边缘锐利
            val verticalVignette = Brush.verticalGradient(
                0f to hero.deepBg.copy(alpha = 0.55f),
                0.3f to Color.Transparent,
                0.78f to Color.Transparent,
                1f to hero.deepBg.copy(alpha = 0.62f)
            )
            Box(Modifier.matchParentSize().background(verticalVignette))

            // 右下角三条主题色斜向装饰条（与品牌图形呼应）
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val barW = 10.dp.toPx()
                val gap = 7.dp.toPx()
                val slant = h * 0.34f
                val specs = listOf(
                    Triple(0, 0.58f, hero.accent.copy(alpha = 0.82f)),
                    Triple(1, 0.44f, hero.accentDim.copy(alpha = 0.72f)),
                    Triple(2, 0.31f, hero.accentMid.copy(alpha = 0.78f))
                )
                specs.forEach { (i, heightRatio, color) ->
                    val rightX = w - i * (barW + gap)
                    val leftX = rightX - barW
                    val topY = h * (1f - heightRatio)
                    val path = Path().apply {
                        moveTo(leftX + slant * heightRatio, topY)
                        lineTo(rightX + slant * heightRatio, topY)
                        lineTo(rightX - slant * 0.22f, h)
                        lineTo(leftX - slant * 0.22f, h)
                        close()
                    }
                    drawPath(path = path, color = color)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth(if (compact) 0.84f else 0.62f)
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier
                            .width(18.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(hero.accent)
                    )
                    Text(
                        text = eyebrow,
                        style = MaterialTheme.typography.labelLarge.copy(
                            letterSpacing = 0.3.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = hero.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (exerciseCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HeroStat(Icons.Outlined.Timer, "约 $estimatedMinutes 分钟")
                        HeroStat(Icons.Outlined.FitnessCenter, "$exerciseCount 个动作")
                        HeroStat(Icons.Outlined.Layers, "$totalSets 组")
                    }
                } else if (!hasItems) {
                    Text(
                        text = "今天没有安排动作。前往计划选择模板或编辑当天。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                } else {
                    Text(
                        text = "当日动作已全部跳过，恢复任意一项即可开练。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }

                Spacer(Modifier.height(2.dp))

                Button(
                    onClick = onStart,
                    enabled = hasItems && canStart,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hero.accent,
                        contentColor = hero.onAccent,
                        disabledContainerColor = Color.White.copy(alpha = 0.16f),
                        disabledContentColor = Color.White.copy(alpha = 0.5f)
                    ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 50.dp)
                        .testTag("start_workout_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "开始训练",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStat(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 1
        )
    }
}

/**
 * 首页主卡片下方三枚等宽圆角描边快捷按钮：今日状态 / 编辑今天 / 快速补记。
 */
@Composable
internal fun TodayQuickActionBar(
    onCondition: () -> Unit,
    onEdit: () -> Unit,
    onQuick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QuickActionChip(
            icon = Icons.Outlined.Tune,
            label = "今日状态",
            tag = "today_condition_button",
            onClick = onCondition,
            modifier = Modifier.weight(1f)
        )
        QuickActionChip(
            icon = Icons.Outlined.EditCalendar,
            label = "编辑今天",
            tag = "today_edit_button",
            onClick = onEdit,
            modifier = Modifier.weight(1f)
        )
        QuickActionChip(
            icon = Icons.Outlined.Add,
            label = "快速补记",
            tag = "today_quick_button",
            onClick = onQuick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuickActionChip(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        modifier = modifier.heightIn(min = 52.dp).testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

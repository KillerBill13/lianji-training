package cn.lianji

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString

/**
 * 动作示范图读取状态：明确区分加载中、解码成功与文件缺失，
 * 确保索引存在但本地图片缺失时立即展示占位图，不再无限转圈。
 */
sealed interface FrameLoadState {
    data object Loading : FrameLoadState
    data class Loaded(val bitmap: ImageBitmap) : FrameLoadState
    data object Missing : FrameLoadState
}

/**
 * 离线动作示范图索引：从 assets/exercise_media_index.json 读取并缓存在内存中，
 * 供动作详情弹窗与训练中主卡片按动作 ID 查询示范图路径。
 */
object ExerciseMediaIndex {
    @Volatile
    private var cached: Map<String, List<String>>? = null

    fun all(context: Context): Map<String, List<String>> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val parsed = runCatching {
                context.assets.open("exercise_media_index.json").bufferedReader().use { reader ->
                    codec.decodeFromString<Map<String, List<String>>>(reader.readText())
                }
            }.getOrDefault(emptyMap())
            cached = parsed
            return parsed
        }
    }

    fun frames(context: Context, moveId: String): List<String> = all(context)[moveId].orEmpty()

    fun hasImages(context: Context, moveId: String): Boolean = frames(context, moveId).isNotEmpty()

    fun assetExists(context: Context, assetPath: String): Boolean = runCatching {
        context.assets.open(assetPath).use { true }
    }.getOrDefault(false)

    fun existingFrames(context: Context, moveId: String): List<String> =
        frames(context, moveId).filter { assetExists(context, it) }
}

/**
 * 离线示范图解码与 LRU 缓存。
 * 对不透明 JPG 照片采用 RGB_565 解码以降低内存占用。
 */
object ExerciseImageCache {
    private val maxKb: Int = run {
        val runtimeKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        (runtimeKb / 10).coerceIn(4 * 1024, 24 * 1024)
    }

    private val cache = object : LruCache<String, ImageBitmap>(maxKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            ((value.width.toLong() * value.height.toLong() * 2L) / 1024L).toInt().coerceAtLeast(1)
    }

    fun decode(context: Context, assetPath: String): ImageBitmap? {
        cache.get(assetPath)?.let { return it }
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bitmap = runCatching {
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }
        }.getOrNull() ?: return null

        val imageBitmap = bitmap.asImageBitmap()
        cache.put(assetPath, imageBitmap)
        return imageBitmap
    }

    fun getCached(assetPath: String?): ImageBitmap? =
        if (assetPath == null) null else cache.get(assetPath)
}

@Composable
fun rememberExerciseFrameState(assetPath: String?): FrameLoadState {
    val context = LocalContext.current
    var state by remember(assetPath) {
        val cached = ExerciseImageCache.getCached(assetPath)
        mutableStateOf<FrameLoadState>(
            when {
                assetPath == null -> FrameLoadState.Missing
                cached != null -> FrameLoadState.Loaded(cached)
                else -> FrameLoadState.Loading
            }
        )
    }
    LaunchedEffect(assetPath) {
        if (assetPath == null) {
            state = FrameLoadState.Missing
            return@LaunchedEffect
        }
        val cached = ExerciseImageCache.getCached(assetPath)
        if (cached != null) {
            state = FrameLoadState.Loaded(cached)
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            ExerciseImageCache.decode(context, assetPath)
        }
        state = if (loaded != null) FrameLoadState.Loaded(loaded) else FrameLoadState.Missing
    }
    return state
}

@Composable
private fun MissingMediaPlaceholder(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 76.dp else 132.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)), shape)
            .testTag("exercise_frame_missing"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.FitnessCenter,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "暂无示范图",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ExerciseFrameViewer(
    moveId: String,
    title: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onFrameCountResolved: ((Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val indexedFrames = remember(moveId) { ExerciseMediaIndex.frames(context, moveId) }
    var availableFrames by remember(moveId) {
        mutableStateOf<List<String>?>(
            when {
                indexedFrames.isEmpty() -> emptyList()
                ExerciseImageCache.getCached(indexedFrames.first()) != null -> indexedFrames
                else -> null
            }
        )
    }

    LaunchedEffect(moveId, indexedFrames) {
        if (indexedFrames.isEmpty()) {
            availableFrames = emptyList()
            onFrameCountResolved?.invoke(0)
            return@LaunchedEffect
        }
        val existing = withContext(Dispatchers.IO) {
            indexedFrames.filter { ExerciseMediaIndex.assetExists(context, it) }
        }
        availableFrames = existing
        onFrameCountResolved?.invoke(existing.size)
        if (existing.size > 1) {
            withContext(Dispatchers.IO) {
                ExerciseImageCache.decode(context, existing[1])
            }
        }
    }

    val frames = availableFrames
    if (frames == null) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(if (compact) 168.dp else 132.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)), shape)
        )
        return
    }

    if (frames.isEmpty()) {
        MissingMediaPlaceholder(modifier = modifier, compact = compact)
        return
    }

    var frameIndex by remember(moveId) { mutableIntStateOf(0) }
    val safeIndex = frameIndex % frames.size
    val shape = RoundedCornerShape(14.dp)
    val canToggle = frames.size > 1
    val toggleFrame = {
        if (canToggle) {
            frameIndex = (frameIndex + 1) % frames.size
        }
    }

    val label = if (frames.size == 1) {
        "示范图 1/1"
    } else if (safeIndex == 0) {
        "起始 1/${frames.size}"
    } else {
        "结束 ${safeIndex + 1}/${frames.size}"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (compact) Modifier.height(168.dp) else Modifier.aspectRatio(3f / 2f).heightIn(max = 280.dp)
            )
            .clip(shape)
            .background(Color.White)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)), shape)
            .semantics {
                contentDescription = "$title $label" + if (canToggle) "，点按切换起止帧" else ""
            }
            .then(
                if (canToggle) {
                    Modifier
                        .testTag("exercise_frame_viewer")
                        .clickable(role = Role.Button, onClickLabel = "切换动作起止帧", onClick = toggleFrame)
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = safeIndex,
            animationSpec = tween(durationMillis = 180),
            label = "exercise_frame_crossfade"
        ) { idx ->
            val path = frames.getOrNull(idx)
            when (val frameState = rememberExerciseFrameState(path)) {
                is FrameLoadState.Loaded -> {
                    Image(
                        bitmap = frameState.bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                FrameLoadState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
                FrameLoadState.Missing -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                            .testTag("exercise_frame_missing"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FitnessCenter,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "暂无示范图",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Surface(
            onClick = toggleFrame,
            enabled = canToggle,
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.68f),
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .minimumInteractiveComponentSize()
                .testTag("exercise_frame_toggle")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
                if (canToggle) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ExercisePreviewDialog(
    move: Move,
    close: () -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    var availableFrameCount by remember(move.id) { mutableIntStateOf(0) }
    Popup(move.title, close) {
        ExerciseFrameViewer(
            moveId = move.id,
            title = move.title,
            compact = false,
            onFrameCountResolved = { availableFrameCount = it }
        )
        Note(
            listOf(
                move.family,
                move.mode.label(),
                move.gear.ifEmpty { listOf("徒手") }.joinToString("、")
            ).filter { it.isNotBlank() }.joinToString(" · ")
        )
        if (move.note.isNotBlank()) {
            Boxed {
                Text("动作要点", style = MaterialTheme.typography.titleSmall)
                Text(move.note, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (availableFrameCount > 1) {
            Note("点击图片或右下角按钮可在起始帧与结束帧间切换。")
        }
        if (actionLabel != null && onAction != null) {
            MainButton(actionLabel, modifier = Modifier.testTag("exercise_preview_action"), f = onAction)
        }
    }
}

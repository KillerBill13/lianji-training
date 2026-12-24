package cn.lianji

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * 24 枚极简运动剪影人物图标：8 大分类基础兜底 + 16 个高频动作簇专属图标。
 * 运行时由 Theme 着色，兼容 6 套主题与浅/深双模式。
 */
enum class MoveIconKey(@DrawableRes val drawableRes: Int, val label: String) {
    // 8 大分类基础兜底
    FAM_PULL(R.drawable.ic_move_fam_pull, "上肢拉"),
    FAM_PUSH_H(R.drawable.ic_move_fam_push_h, "水平推"),
    FAM_PUSH_V(R.drawable.ic_move_fam_push_v, "垂直推"),
    FAM_KNEE(R.drawable.ic_move_fam_knee, "膝主导"),
    FAM_HIP(R.drawable.ic_move_fam_hip, "髋主导"),
    FAM_CORE(R.drawable.ic_move_fam_core, "核心"),
    FAM_CARDIO(R.drawable.ic_move_fam_cardio, "体能"),
    FAM_OTHER(R.drawable.ic_move_fam_other, "其他"),

    // 16 个高频动作簇
    PULLUP(R.drawable.ic_move_pullup, "引体悬垂"),
    ROW(R.drawable.ic_move_row, "划船"),
    PULLDOWN(R.drawable.ic_move_pulldown, "高位下拉"),
    CURL(R.drawable.ic_move_curl, "弯举"),
    BENCH_PRESS(R.drawable.ic_move_bench_press, "卧推"),
    PUSHUP(R.drawable.ic_move_pushup, "俯卧撑"),
    DIP_TRICEP(R.drawable.ic_move_dip_tricep, "臂屈伸"),
    RAISE_FLY(R.drawable.ic_move_raise_fly, "平举飞鸟"),
    SQUAT(R.drawable.ic_move_squat, "深蹲"),
    LUNGE(R.drawable.ic_move_lunge, "箭步分腿蹲"),
    DEADLIFT(R.drawable.ic_move_deadlift, "硬拉早安"),
    HIP_THRUST(R.drawable.ic_move_hip_thrust, "臀桥臀推"),
    SWING_OLY(R.drawable.ic_move_swing_oly, "摆动高翻"),
    PLANK_ISO(R.drawable.ic_move_plank_iso, "平板支撑"),
    CRUNCH_ABS(R.drawable.ic_move_crunch_abs, "卷腹举腿"),
    STRETCH_ROLL(R.drawable.ic_move_stretch_roll, "拉伸放松");

    val isCluster: Boolean get() = ordinal >= PULLUP.ordinal
}

private data class ClusterRule(
    val key: MoveIconKey,
    val titleTerms: List<String>,
    val searchTerms: List<String>,
    val families: Set<String> = emptySet(),
    val modes: Set<Mode> = emptySet(),
    val gearTerms: List<String> = emptyList(),
    val antiTitleTerms: List<String> = emptyList()
)

private val clusterRules: List<ClusterRule> = listOf(
    ClusterRule(
        key = MoveIconKey.STRETCH_ROLL,
        titleTerms = listOf("拉伸", "泡沫轴", "放松", "松解", "滚轴", "瑜伽", "猫牛", "婴儿式", "胸椎旋转", "伸展"),
        searchTerms = listOf("stretch", "foam roll", "mobility", "smr", "yoga", "adductor", "piriformis"),
        families = setOf("其他"),
        modes = setOf(Mode.HOLD),
        gearTerms = listOf("泡沫轴")
    ),
    ClusterRule(
        key = MoveIconKey.PULLUP,
        titleTerms = listOf("引体", "悬垂", "借力引体", "双力臂"),
        searchTerms = listOf("pullup", "pull-up", "chin-up", "chinup", "muscle up", "hanging"),
        families = setOf("上肢拉"),
        gearTerms = listOf("单杠")
    ),
    ClusterRule(
        key = MoveIconKey.PULLDOWN,
        titleTerms = listOf("下拉", "面拉", "直臂下压"),
        searchTerms = listOf("pulldown", "pull-down", "face pull", "straight-arm"),
        families = setOf("上肢拉"),
        gearTerms = listOf("高位下拉机", "龙门架")
    ),
    ClusterRule(
        key = MoveIconKey.ROW,
        titleTerms = listOf("划船", "反手划船", "俯身划船", "坐姿划船", "澳式引体", "反向划船"),
        searchTerms = listOf("row", "inverted row", "t-bar"),
        families = setOf("上肢拉")
    ),
    ClusterRule(
        key = MoveIconKey.CURL,
        titleTerms = listOf("弯举", "锤式", "二头", "集中弯举", "牧师凳"),
        searchTerms = listOf("bicep", "curl", "preacher", "concentration curl", "hammer curl"),
        antiTitleTerms = listOf("腿弯举", "腘绳肌", "手腕", "腕弯举")
    ),
    ClusterRule(
        key = MoveIconKey.BENCH_PRESS,
        titleTerms = listOf("卧推", "上斜推", "下斜推", "平板推", "地板卧推", "窄距卧推"),
        searchTerms = listOf("bench press", "chest press", "floor press", "incline press", "decline press"),
        families = setOf("水平推"),
        gearTerms = listOf("卧推凳")
    ),
    ClusterRule(
        key = MoveIconKey.PUSHUP,
        titleTerms = listOf("俯卧撑", "击掌俯卧撑", "钻石俯卧撑"),
        searchTerms = listOf("pushup", "push-up", "push up"),
        families = setOf("水平推"),
        modes = setOf(Mode.BODY)
    ),
    ClusterRule(
        key = MoveIconKey.DIP_TRICEP,
        titleTerms = listOf("臂屈伸", "双杠", "下压", "三头", "颅骨粉碎", "碎颅", "俯身臂屈伸"),
        searchTerms = listOf("dip", "tricep", "pushdown", "skullcrusher", "kickback", "extension"),
        antiTitleTerms = listOf("腿屈伸", "伸膝", "伸髋", "背屈伸", "下拉", "直臂下压", "山羊挺身")
    ),
    ClusterRule(
        key = MoveIconKey.RAISE_FLY,
        titleTerms = listOf("飞鸟", "夹胸", "平举", "侧平举", "前平举", "俯身飞鸟", "蝴蝶机", "提臂"),
        searchTerms = listOf("fly", "flyes", "pec deck", "lateral raise", "front raise", "rear delt", "crossover"),
        antiTitleTerms = listOf("俯卧提臂", "小腿", "提踵")
    ),
    ClusterRule(
        key = MoveIconKey.SQUAT,
        titleTerms = listOf("深蹲", "高脚杯", "箱式蹲", "前蹲", "颈后蹲", "哈克", "泽奇", "过顶蹲"),
        searchTerms = listOf("squat", "goblet", "hack squat", "zercher"),
        families = setOf("膝主导"),
        antiTitleTerms = listOf("箭步", "分腿蹲", "弓步", "保加利亚")
    ),
    ClusterRule(
        key = MoveIconKey.LUNGE,
        titleTerms = listOf("箭步", "弓步", "分腿蹲", "保加利亚", "跨步", "蹬台阶", "侧蹲", "登阶"),
        searchTerms = listOf("lunge", "split squat", "bulgarian", "step-up", "step up"),
        families = setOf("膝主导")
    ),
    ClusterRule(
        key = MoveIconKey.DEADLIFT,
        titleTerms = listOf("硬拉", "罗马尼亚", "早安", "直腿硬拉", "相扑硬拉", "山羊挺身", "背屈伸"),
        searchTerms = listOf("deadlift", "romanian", "good morning", "rdl", "hyperextension"),
        families = setOf("髋主导")
    ),
    ClusterRule(
        key = MoveIconKey.HIP_THRUST,
        titleTerms = listOf("臀桥", "臀推", "顶髋", "单腿桥", "髋外展", "驴踢"),
        searchTerms = listOf("hip thrust", "glute bridge", "bridge", "glute kickback"),
        families = setOf("髋主导")
    ),
    ClusterRule(
        key = MoveIconKey.SWING_OLY,
        titleTerms = listOf("壶铃摆动", "摆动", "高翻", "抓举", "挺举", "借力推", "翻站", "甩", "药球砸"),
        searchTerms = listOf("kettlebell swing", "clean", "snatch", "jerk", "thruster", "slam"),
        gearTerms = listOf("壶铃", "药球")
    ),
    ClusterRule(
        key = MoveIconKey.PLANK_ISO,
        titleTerms = listOf("平板支撑", "侧平板", "死虫", "鸟狗", "空心支撑", "静力", "熊爬", "俯卧提臂", "超人式"),
        searchTerms = listOf("plank", "dead bug", "bird dog", "hollow hold", "superman", "isometric"),
        families = setOf("核心"),
        modes = setOf(Mode.HOLD)
    ),
    ClusterRule(
        key = MoveIconKey.CRUNCH_ABS,
        titleTerms = listOf("卷腹", "仰卧起坐", "举腿", "俄罗斯转体", "健腹轮", "收腹", "踩单车", "折刀", "伐木", "侧屈"),
        searchTerms = listOf("crunch", "sit-up", "situp", "leg raise", "russian twist", "ab roller", "jackknife", "woodchop"),
        families = setOf("核心")
    )
)

fun familyFallbackIcon(family: String): MoveIconKey = when (family) {
    "上肢拉" -> MoveIconKey.FAM_PULL
    "水平推" -> MoveIconKey.FAM_PUSH_H
    "垂直推" -> MoveIconKey.FAM_PUSH_V
    "膝主导" -> MoveIconKey.FAM_KNEE
    "髋主导" -> MoveIconKey.FAM_HIP
    "核心" -> MoveIconKey.FAM_CORE
    "体能" -> MoveIconKey.FAM_CARDIO
    else -> MoveIconKey.FAM_OTHER
}

/**
 * 基于中文名称、英文别名、器材、训练模式与动作分类计算加权得分，
 * 择优映射到区分度最高的人物剪影图标；未达阈值时回退至 8 大分类基础图标。
 */
fun resolveMoveIcon(move: Move): MoveIconKey {
    val title = move.title.lowercase()
    val search = move.search.lowercase()
    val gearText = move.gear.joinToString(" ").lowercase()

    // 对高识别度复合词做精确优先
    if (title.contains("站姿推举") || title.contains("杠铃推举") || title.contains("哑铃推举") || title.contains("肩推") || title.contains("严格推举")) {
        return MoveIconKey.FAM_PUSH_V
    }
    if (title.contains("波比") || title.contains("开合跳") || title.contains("跳绳") || title.contains("冲刺跑") || title.contains("高抬腿")) {
        return MoveIconKey.FAM_CARDIO
    }

    var bestKey: MoveIconKey? = null
    var bestScore = 0
    for (rule in clusterRules) {
        if (rule.antiTitleTerms.any { title.contains(it.lowercase()) }) continue
        var score = 0
        val titleHits = rule.titleTerms.count { title.contains(it.lowercase()) }
        val searchHits = rule.searchTerms.count { search.contains(it.lowercase()) }
        if (titleHits > 0) score += 10 + (titleHits - 1) * 3
        if (searchHits > 0) score += 6 + (searchHits - 1) * 2
        if (move.family in rule.families && score > 0) score += 2
        if (move.mode in rule.modes && score > 0) score += 2
        if (rule.gearTerms.any { gearText.contains(it.lowercase()) } && score > 0) score += 2

        if (score > bestScore) {
            bestScore = score
            bestKey = rule.key
        }
    }
    return if (bestKey != null && bestScore >= 6) bestKey else familyFallbackIcon(move.family)
}

@Composable
fun MoveIconBadge(
    move: Move,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    dimmed: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val iconKey = remember(move.id, move.title, move.family, move.search, move.mode, move.gear) {
        resolveMoveIcon(move)
    }
    val shape = RoundedCornerShape(12.dp)
    val bgColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (dimmed) 0.45f else 0.85f)
    val fgColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = if (dimmed) 0.5f else 1f)
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = if (dimmed) 0.08f else 0.16f)

    val containerModifier = modifier
        .then(if (onClick != null) Modifier.minimumInteractiveComponentSize() else Modifier)
        .size(size)
        .clip(shape)
        .background(bgColor)
        .border(BorderStroke(1.dp, borderColor), shape)
        .then(
            if (onClick != null) {
                Modifier.clickable(role = Role.Image, onClickLabel = "查看动作示范图与要点", onClick = onClick)
            } else Modifier
        )

    Box(containerModifier, contentAlignment = Alignment.Center) {
        Icon(
            painter = painterResource(iconKey.drawableRes),
            contentDescription = "${move.title}（${iconKey.label}图标）",
            tint = fgColor,
            modifier = Modifier.size((size.value * 0.64f).dp).alpha(if (dimmed) 0.65f else 1f)
        )
    }
}

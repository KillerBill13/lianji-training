package cn.lianji

import kotlinx.serialization.Serializable

// 由经过验证的传感器适配器产生。不给整组时间伪造向心位移。
// 只接受对应组内完整幅度、最大向心意图、首个有效重复的实测向心段。
@Serializable data class RepEvent(
    val schema:Int,val exerciseId:String,val source:String,val fromEpochMs:Long,
    val toEpochMs:Long,val concentricMeters:Double,val maximalIntent:Boolean,
    val fullRange:Boolean,val firstClean:Boolean
) {
    fun meanVelocity(r:SetEntry):Double {
        require(schema==1 && source.isNotBlank() && source.length<=180 && exerciseId==r.rx.id)
        require(!r.guessed && !r.quick && fullRange && maximalIntent && firstClean)
        val end=requireNotNull(r.endedAt)
        val work=requireNotNull(r.workMs)
        require(fromEpochMs>=end-work && toEpochMs<=end && toEpochMs>fromEpochMs)
        require(concentricMeters in 0.01..3.0)
        return (1000.0*concentricMeters/(toEpochMs-fromEpochMs)).also { require(it in 0.01..6.0) }
    }
}

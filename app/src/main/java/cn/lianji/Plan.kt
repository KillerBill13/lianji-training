package cn.lianji

import kotlin.math.*

fun blank(id:String=uid())=Plan(id,"三阶段 · 空白",List(7){Lesson()},
    listOf(Phase("积累",4),Phase("转化",3),Phase("实现",1)))
fun Plan.slot(pos:Int):Slot {
    if(pos !in 0 until length)
        return Slot(this,pos,null,Lesson(),if(pos<0)"尚未开始" else "周期完成")
    val round=pos/days.size
    var remaining=round
    val phase=phases.first { p -> if(remaining<p.rounds) true else {remaining-=p.rounds;false} }
    val d=pos%days.size
    return Slot(this,pos,phase,patches[pos]?:days[d],phase.title+" · 第 "+(round+1)+" 轮 / 第 "+(d+1)+" 天")
}
fun Book.slot(day:Int):Slot {
    var at=day
    var customDay:Lesson?=null
    fun resolved(slot:Slot):Slot = customDay?.let { slot.copy(lesson=it,label="单日调整") }?:slot
    for(op in run.ops.asReversed()) {
        when(op.kind) {
            Kind.MOVE,Kind.SWAP -> {
                val a=op.to
                val b=op.at
                at=when {
                    at==a -> b
                    op.kind==Kind.SWAP -> if(at==b)a else at
                    b>a && at>a && at<=b -> at-1
                    b<a && at>=b && at<a -> at+1
                    else -> at
                }
            }
            Kind.REPLACE -> if(at==op.at && customDay==null)customDay=op.lesson
            Kind.INSERT -> if(at>=op.at) {
                val i=at-op.at
                if(i<op.count) {
                    val temp=op.planId?.let { plan(it).slot(i+op.offset) }
                    return resolved(temp?.copy(label="临时 · "+temp.label)
                        ?: Slot(plan(),-1,null,op.lesson?:Lesson(),"插入日"))
                }
                at-=op.count
            }
            Kind.ADVANCE -> if(at>=op.at) at+=op.count
            Kind.RESUME -> if(at>=op.at) at-=op.count
        }
    }
    return resolved(plan().slot(at-run.start))
}
fun Book.blocked(m:Move,day:Int=today()):Boolean = day==stateDay &&
    (m.gear.any { it in unavailable } || m.risk.any { it in pain } || pain.isNotEmpty() && m.risk.isEmpty())
fun Book.choices(id:String,query:String,day:Int=today()):List<Move> {
    val anchor=moves[id]
    return moves.values.asSequence().filter { m ->
        id!=m.id && !blocked(m,day) && (m.title+" "+m.search+" "+m.family+" "+m.gear.joinToString()).contains(query.trim(),true)
    }.sortedByDescending { (if(it.family==anchor?.family)4 else 0)+(if(it.mode==anchor?.mode)2 else 0) }
        .take(60).toList()
}
fun Rx.replaced(m:Move):Rx {
    val n=if(m.mode.timed)30 else 5
    return Rx(m.id,sets,n,n,rest=rest,goal=goal,easy=easy)
}
// 图表只需要组数，无须为每根柱子重复拟合整段历史。
private fun Rx.plannedSets(phase:Phase,fatigue:Int,test:Int):Int {
    if(test!=0 || fixed || interval)return sets
    val scale=(1+phase.influence*(phase.volume-1))*listOf(1.0,0.8,0.5)[fatigue]
    return (sets*scale).roundToInt().coerceIn(1,100)
}
fun Book.plannedSets(day:Int):Int {
    val s=slot(day)
    val v=s.phase?:Phase("自选")
    if(day==stateDay && s.lesson.test>0 && (pain.isNotEmpty()||fatigue==2))return 0
    return s.lesson.items.filter{!it.skip && !(day==stateDay && fatigue==2 && it.interval) && !blocked(moves.getValue(it.id),day) && moves.getValue(it.id).mode!=Mode.CARDIO}
        .sumOf{it.plannedSets(v,if(day==stateDay)fatigue else 0,s.lesson.test)}
}
fun State.preview(day:Int,history:List<Session> = logs):Lesson {
    val slot=book.slot(day)
    val p=slot.plan
    val phase=slot.phase?:Phase("自选")
    val todayState=day==book.stateDay
    val fatigue=if(todayState)book.fatigue else 0
    return slot.lesson.copy(items=slot.lesson.items.map { original ->
        val m=book.moves.getValue(original.id)
        val x=original.copy(skip=original.skip || book.blocked(m,day) ||
            (todayState && fatigue==2 && original.interval))
        if(day==book.stateDay && (book.pain.isNotEmpty()||fatigue==2) && slot.lesson.test>0)x.copy(skip=true)
        else if(slot.lesson.test>0 || x.fixed || x.interval || x.skip) x
        else {
            val forecast=Model.propose(x,m,p.tune,phase,if(day>=today())history else history.filter{it.day<=day},book.profiles[x.id],
                if(day>today())(day-today())/p.days.size else 0)
            val sets=x.plannedSets(phase,fatigue,slot.lesson.test)
            val y=forecast.copy(sets=sets)
            if(fatigue==0)y else y.copy(easy=true,goal=(y.goal-1).coerceAtLeast(1.0),
                kg=if(m.mode==Mode.LOAD)y.kg?.let { min(it,Model.round(it*0.9,m.step)) } else y.kg)
        }
    })
}
fun Book.withPlan(p:Plan):Book {
    val old=plans.indexOfFirst {it.id==p.id}
    return copy(plans=if(old<0)plans+p else plans.at(old,p))
}
fun Book.withOp(op:Op):Book {
    require(min(op.at,if(op.kind==Kind.MOVE||op.kind==Kind.SWAP)op.to else op.at)>=today())
    return copy(run=run.copy(ops=run.ops+op))
}
fun Plan.moveIds():Set<String> = ((days+patches.values).flatMap { it.items }.map { it.id }+goals.map { it.id }).toSet()
fun Book.pack(id:String=run.id):Pack {
    val p=plan(id)
    return Pack(plan=p,moves=p.moveIds().map { moves.getValue(it) })
}
fun Book.addPack(p:Pack):Book {
    verifyPack(p)
    // 同键不同定义不覆盖。为新动作和引用分配新键。
    val map=moves.toMutableMap()
    val ids=p.moves.associate { m ->
        val id=if(map[m.id]!=null && map[m.id]!=m)uid() else m.id
        map[id]=m.copy(id=id)
        m.id to id
    }
    fun lesson(l:Lesson) = l.copy(items=l.items.map { it.copy(id=ids.getValue(it.id)) })
    val plan=p.plan
    val added=plan.copy(id=uid(),title=if(plans.any{it.title==plan.title})plan.title.take(60)+" · 副本" else plan.title,
        days=plan.days.map(::lesson),patches=plan.patches.mapValues { lesson(it.value) },
        goals=plan.goals.map { it.copy(id=ids.getValue(it.id)) })
    return copy(moves=map,plans=plans+added)
}

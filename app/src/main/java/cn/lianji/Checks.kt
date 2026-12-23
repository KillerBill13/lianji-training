package cn.lianji

private fun key(s:String) = require(s.isNotBlank() && s.length<=180 && s.none{it=='\n'||it=='\r'})
fun validateMove(m:Move) {
    key(m.id);key(m.title);key(m.family)
    require(m.step in 0.001..100.0 && m.note.length<=500 && m.search.length<=600)
    (m.gear+m.risk).forEach(::key)
}
private fun checkRx(x:Rx,m:Map<String,Move>) {
    require(x.id in m && x.sets in 1..100 && x.lo in 1..86400 && x.hi in x.lo..86400)
    require(x.rest in 0..86400 && x.limit in 0..86400 && x.goal in 1.0..10.0 && x.factor in 0.1..5.0)
    require(x.kg==null || x.kg in 0.0..3000.0)
}
fun checkLesson(l:Lesson,m:Map<String,Move>) {
    key(l.title);require(l.test in 0..2 && l.items.size<=100)
    l.items.forEach{checkRx(it,m)}
}
fun verifyPlan(p:Plan,m:Map<String,Move>) {
    key(p.id);key(p.title)
    require(p.days.size in 1..60 && p.phases.size in 1..50 && p.weekly in 1..100)
    p.phases.forEach {
        key(it.title)
        require(it.rounds in 1..100 && it.intensity in 0.5..1.5 && it.volume in 0.2..2.0 && it.influence in 0.0..1.0)
    }
    require(p.length<=20000 && p.patches.keys.all { it in 0 until p.length })
    (p.days+p.patches.values).forEach { checkLesson(it,m) }
    p.goals.forEach{ require(it.id in m && it.value in 1..86400 && it.limit in 0..86400 && (it.kg==null || it.kg in 0.0..3000.0)) }
    with(p.tune) {
        require(gain in 0.02..0.10 && manual in 1.3..5.0 && estimated in 0.01..0.49 &&
            history in 2..30 && trend in 0.0..1.0 && tempo in 0.0..0.8)
    }
}
fun verifyPack(p:Pack) {
    require(p.type=="lianji.plan" && p.schema==1 && p.moves.size<=3000)
    val m=p.moves.associateBy { it.id }
    require(p.moves.size==m.size)
    p.moves.forEach(::validateMove)
    verifyPlan(p.plan,m)
}
fun verifyBook(b:Book) {
    require(b.moves.size<=20000 && b.plans.size in 1..500 && b.palette in 0..5 && b.fatigue in 0..2)
    require(b.plans.map{it.id}.distinct().size==b.plans.size)
    b.moves.forEach { (k,m)-> require(m.id==k);validateMove(m) }
    b.plans.forEach { verifyPlan(it,b.moves) }
    b.plan()
    require(b.run.start in -100000..200000 && b.run.ops.size<=2000)
    b.templates.forEach { checkLesson(it,b.moves) }
    b.run.ops.forEach { op ->
        require(op.at in -100000..200000 && op.to in -100000..200000 && op.count in 1..20000 && op.offset in 0..20000)
        op.lesson?.let { checkLesson(it,b.moves) }
        op.planId?.let { b.plan(it) }
        if(op.kind==Kind.REPLACE)require(op.lesson!=null)
    }
    b.profiles.forEach { (id,c) ->
        key(c.source)
        require(id in b.moves && c.oneMaxKg in 0.1..3000.0 && c.points.size in 3..200)
        require(c.points.all { it.speed in 0.01..6.0 && it.kg in 0.01..c.oneMaxKg })
    }
}
fun checkSession(s:Session,b:Book) {
    key(s.id);checkLesson(s.lesson,b.moves)
    require(s.day in -100000..200000 && s.index in s.lesson.items.indices)
    require(s.rows.size<=2000 && s.rows.distinctBy{it.key}.size==s.rows.size)
    require(s.carry in 0L..315360000000L && s.checked>=s.base && s.base>=0 && s.note.length<=10000)
    require(s.autoLeft in 0..100 && s.autoWork in 0..7200 && s.autoRest in 0..7200)
    require((s.stage==Stage.WORK)==(s.start!=null))
    if(s.stage==Stage.REST)require(s.due!=null && s.rows.isNotEmpty())
    if(s.due!=null)require((s.stage==Stage.REST||s.stage==Stage.WORK) && s.due>=s.base)
    s.rows.forEach { r ->
        key(r.key);checkRx(r.rx,b.moves)
        require(r.index in s.lesson.items.indices && (r.workMs==null || r.workMs in 1L..604800000L))
        require(r.expectedMs in 0L..86400000L && (r.actualMs==null || r.actualMs>=0))
        require(r.rpe==null || r.rpe in 1.0..10.0)
        require(r.speed==null || r.speed in 0.01..6.0)
        require(r.reps==null || r.reps in 1..9999)
        require(r.kg==null || r.kg in 0.0..3000.0)
        if(r.saved)require(if(b.moves.getValue(r.rx.id).mode.timed)r.workMs!=null else r.reps!=null)
        if(s.stage==Stage.DONE)require(r.saved)
    }
}
fun verified(v:Backup):State {
    require(v.type=="lianji.full" && v.schema==1)
    val s=v.state
    verifyBook(s.book)
    require(s.logs.size<=100000 && s.logs.map { it.id }.distinct().size==s.logs.size)
    s.logs.forEach { require(it.stage==Stage.DONE);checkSession(it,s.book) }
    val a=s.live?.let {
        checkSession(it,s.book)
        require(it.stage!=Stage.DONE && s.logs.none{ l -> l.id==it.id })
        if(it.running)Machine.interrupt(it,it.checked) else it
    }
    return s.copy(live=a,logs=s.logs.ordered())
}

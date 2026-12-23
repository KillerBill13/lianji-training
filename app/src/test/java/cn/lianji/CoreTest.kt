package cn.lianji

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    val move=Move("a","推","水平推",Mode.LOAD)
    val rx=Rx("a",2,5,6,50.0,60)
    val day=Lesson("推日",listOf(rx))
    val p=Plan("p","计划",listOf(day,Lesson()),listOf(Phase("积累",10)))
    val b=Book(mapOf("a" to move),listOf(p),Run("p",100))
    fun ready()=Machine.fresh(100,"计划",day,Stamp(1000,9000,9))
    fun first()=Machine.end(Machine.start(ready(),2000),12000)
    @Test fun savingDoesNotChangeRest() {
        val s=first()
        val a=Machine.confirm(s,s.rows.single().key,6,50.0,null,null,"",Mode.LOAD)
        assertEquals(72000L,requireNotNull(a.due))
        assertEquals(10000L,requireNotNull(a.rows.single().workMs))
        val c=Machine.start(a,82000)
        assertEquals(70000L,requireNotNull(c.rows.single().actualMs))
        assertEquals(60000L,c.rows.single().expectedMs)
        assertTrue(c.rows.single().saved)
    }
    @Test fun guessedTimeAndWeight() {
        val s=Machine.advance(first(),81000).first
        val a=Machine.missed(s,82000)
        assertEquals(10000L,requireNotNull(a.rows.last().workMs))
        assertTrue(a.rows.first().restEstimated)
        assertNull(Model.pace(a.rows.last()))
        assertEquals(0.25,Model.signal(a.rows.last(),emptyList(),null,Tune()).weight,0.0001)
        assertTrue(runCatching{Machine.missed(ready(),2000)}.isFailure)
        assertTrue(runCatching{Machine.missed(first(),16000)}.isFailure)
    }
    @Test fun idempotentDeadline() {
        val a=Machine.advance(first(),72000)
        assertNotNull(a.second)
        assertNull(Machine.advance(a.first,72001).second)
        assertEquals(Stage.READY,a.first.stage)
        assertEquals(87000L,requireNotNull(Machine.extend(first(),15000).due))
    }
    @Test fun intervalCatchup() {
        val a=Machine.intervals(ready(),1000,20,10,3)
        val b=Machine.advance(a,81000).first
        assertEquals(3,b.rows.size)
        assertTrue(b.rows.none{it.saved})
        assertEquals(listOf(20000L,20000L,20000L),b.rows.map{it.workMs})
        assertEquals(listOf(10000L,10000L,null),b.rows.map{it.actualMs})
        assertEquals(Stage.READY,b.stage)
        assertNull(b.due)
    }
    @Test fun notPerformed(){
        val s=first()
        val x=Machine.discardDraft(s,s.rows.last().key)
        assertEquals(Stage.READY,x.stage)
        assertNull(x.due)
        assertTrue(x.rows.isEmpty())
    }
    @Test fun interruption() {
        val a=Machine.interrupt(first(),18000)
        val b=Machine.resume(a,Stamp(900000,999999,10))
        val c=Machine.start(b,901000)
        assertEquals(18000L,c.length(901000))
        assertNull(c.rows.first().actualMs)
        assertTrue(c.rows.first().separated)
    }
    @Test fun formatAndUnits() {
        assertEquals(90,span("","90"))
        assertEquals(90,span("1","30"))
        assertEquals(150,span("1","90"))
        assertEquals(100.0,shown(kilograms(100.0,true),true),1e-8)
        assertTrue(runCatching{span("-1","0")}.isFailure)
    }
    @Test fun timingIsNotVelocity() {
        val c=Calibration("传感器",100.0,listOf(Point(1.0,40.0),Point(0.8,60.0),Point(0.6,80.0)))
        assertEquals(70.0,requireNotNull(Model.velocity(c,0.7,"传感器")),1e-7)
        assertNull(Model.velocity(c,0.7,"不同设备"))
        assertNull(Model.velocity(c,0.4,"传感器"))
        val r=first().rows.first().copy(reps=5)
        assertEquals(2.0,requireNotNull(Model.pace(r)),1e-9)
        assertNull(Model.signal(r,emptyList(),c,Tune()).relative)
        val event=RepEvent(1,"a","传感器",11000,11500,0.35,true,true,true)
        assertEquals(0.7,event.meanVelocity(r),1e-7)
        assertTrue(runCatching{event.copy(exerciseId="b").meanVelocity(r)}.isFailure)
    }
    @Test fun shiftAndUndo() {
        val r=b.copy(run=b.run.copy(ops=listOf(Op(Kind.INSERT,100,2),Op(Kind.SWAP,102,to=103))))
        assertTrue(r.slot(101).lesson.items.isEmpty())
        assertEquals(day,r.slot(103).lesson)
        assertTrue(r.slot(102).lesson.items.isEmpty())
        assertEquals(day,b.slot(100).lesson)
    }
    @Test fun packagesIndependent() {
        val plan=codec.decodeFromString<Pack>(codec.encodeToString(b.pack()))
        verifyPack(plan)
        assertFalse(codec.encodeToString(plan).contains("logs"))
        val s=State(b,first())
        val a=verified(codec.decodeFromString<Backup>(codec.encodeToString(Backup(state=s))))
        assertEquals(Stage.INTERRUPTED,a.live?.stage)
        assertTrue(runCatching{verified(Backup(schema=99,state=s))}.isFailure)
        val copy=b.addPack(plan.copy(moves=listOf(move.copy(title="换名称"))))
        assertEquals(move,copy.moves["a"])
        assertNotEquals("a",copy.plans.last().days.first().items.single().id)
    }
    @Test fun phaseStrengthAndVolume() {
        val phase=Phase("转化",10,1.1,1.5,0.5)
        val book=b.withPlan(p.copy(phases=listOf(phase)))
        val x=State(book).preview(100).items.first()
        assertEquals(3,x.sets)
        assertEquals(52.5,requireNotNull(x.kg),1e-7)
        assertEquals(2,State(b).preview(100).items.first().sets)
    }
    @Test fun noProgressFromGuessesOrMisses() {
        val sample=first().rows.single().copy(reps=6,saved=true,rpe=7.0)
        fun next(row:SetEntry):Double {
            val a=first().copy(stage=Stage.DONE,due=null,rows=listOf(row,row.copy(key=uid())))
            return requireNotNull(Model.propose(rx,move,Tune(),Phase("增力"),listOf(a,a.copy(id=uid())),null,0).kg)
        }
        assertEquals(52.5,next(sample),1e-7)
        assertEquals(50.0,next(sample.copy(guessed=true)),1e-7)
        assertEquals(50.0,next(sample.copy(reps=4)),1e-7)
        assertEquals(50.0,next(sample.copy(rpe=10.0)),1e-7)
    }
    @Test fun formalOnly() {
        val row=first().rows.first().copy(reps=6,saved=true)
        val a=ready().copy(rows=listOf(row),stage=Stage.DONE)
        val goal=Goal("a",8,50.0,10)
        assertEquals(0,goal.best(State(b,logs=listOf(a.copy(lesson=day.copy(test=1))))))
        assertEquals(6,goal.best(State(b,logs=listOf(a.copy(lesson=day.copy(test=2))))))
    }
}

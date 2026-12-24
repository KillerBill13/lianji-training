package com.example

import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import cn.lianji.Alerts
import cn.lianji.ExerciseImageCache
import cn.lianji.ExerciseMediaIndex
import cn.lianji.Machine
import cn.lianji.MoveIconKey
import cn.lianji.defaults
import cn.lianji.resolveMoveIcon
import cn.lianji.stamp
import cn.lianji.today
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("练迹", appName)
  }

  @Test
  fun `default plan and controller notification`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Alerts.channels(context)
    val s = defaults(context)
    assertEquals(3, s.book.plan().phases.size)
    assertTrue(s.book.plan().days.all { it.items.isEmpty() })
    assertEquals(2, s.book.plans.size)
    assertTrue(s.book.templates.any { it.items.any { r -> r.interval } })
    val n = Alerts.controller(context, s)
    assertEquals(Alerts.LOW, n.channelId)
    assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
    assertTrue(n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
  }

  @Test
  fun `active controller has start and end actions`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    Alerts.channels(context)
    val s = defaults(context)
    val a = Machine.fresh(today(), "演示", s.book.plans.last().days.first(), context.stamp())
    val n = Alerts.controller(context, s.copy(live = a))
    assertTrue(n.actions.any { it.title == "开始动作" })
    val m = Alerts.controller(context, s.copy(live = Machine.start(a, a.base + 1000)))
    assertTrue(m.actions.any { it.title == "结束动作" })
  }

  @Test
  fun `bundled Chinese catalog and media index match assets`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val s = defaults(context)
    val fedMoves = s.book.moves.keys.count { it.startsWith("fed:") }
    assertEquals(887, fedMoves)

    val index = ExerciseMediaIndex.all(context)
    val fedMedia = index.keys.count { it.startsWith("fed:") }
    val legacyMedia = index.keys.count { it.startsWith("ex") }
    assertEquals(873, fedMedia)
    assertEquals(12, legacyMedia)
    assertFalse("ex4 (Burpees) has no upstream images", ExerciseMediaIndex.hasImages(context, "ex4"))
    assertFalse("ex8 should stay unmapped to avoid wrong implement", ExerciseMediaIndex.hasImages(context, "ex8"))

    val uniquePaths = index.values.flatten().toSet()
    assertEquals(1746, uniquePaths.size)
    uniquePaths.forEach { path ->
      context.assets.open(path).use { stream ->
        assertTrue("Expected non-empty asset $path", stream.read() >= 0)
      }
    }

    val pullupFrames = ExerciseMediaIndex.frames(context, "ex0")
    assertEquals(2, pullupFrames.size)
    assertNotNull(ExerciseImageCache.decode(context, pullupFrames[0]))
    assertNotNull(ExerciseImageCache.decode(context, pullupFrames[1]))
  }

  @Test
  fun `all 24 silhouette icons load and score moves distinctively`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(24, MoveIconKey.entries.size)
    MoveIconKey.entries.forEach { key ->
      assertNotNull("Drawable missing for $key", context.getDrawable(key.drawableRes))
    }

    val s = defaults(context)
    val moves = s.book.moves
    val clusterHits = moves.values.count { resolveMoveIcon(it).isCluster }
    assertTrue("Expected > 50% cluster icon coverage, got $clusterHits / ${moves.size}", clusterHits > moves.size / 2)

    assertEquals(MoveIconKey.PULLUP, resolveMoveIcon(moves.getValue("ex0")))
    assertEquals(MoveIconKey.PUSHUP, resolveMoveIcon(moves.getValue("ex1")))
    assertEquals(MoveIconKey.SQUAT, resolveMoveIcon(moves.getValue("ex2")))
    assertEquals(MoveIconKey.PLANK_ISO, resolveMoveIcon(moves.getValue("ex3")))
    assertEquals(MoveIconKey.FAM_CARDIO, resolveMoveIcon(moves.getValue("ex4")))
    assertEquals(MoveIconKey.ROW, resolveMoveIcon(moves.getValue("ex5")))
    assertEquals(MoveIconKey.BENCH_PRESS, resolveMoveIcon(moves.getValue("ex6")))
    assertEquals(MoveIconKey.SQUAT, resolveMoveIcon(moves.getValue("ex7")))
    assertEquals(MoveIconKey.DEADLIFT, resolveMoveIcon(moves.getValue("ex8")))
    assertEquals(MoveIconKey.FAM_PUSH_V, resolveMoveIcon(moves.getValue("ex9")))
    assertEquals(MoveIconKey.PULLDOWN, resolveMoveIcon(moves.getValue("ex11")))
    assertEquals(MoveIconKey.PLANK_ISO, resolveMoveIcon(moves.getValue("ex17")))
  }

  @Test
  fun `missing image assets resolve cleanly to empty and null`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertFalse(ExerciseMediaIndex.assetExists(context, "exercises/Does_Not_Exist/0.jpg"))
    assertEquals(null, ExerciseImageCache.decode(context, "exercises/Does_Not_Exist/0.jpg"))
    assertTrue(ExerciseMediaIndex.existingFrames(context, "ex4").isEmpty())
    assertTrue(ExerciseMediaIndex.existingFrames(context, "unknown_move_id").isEmpty())
  }
}

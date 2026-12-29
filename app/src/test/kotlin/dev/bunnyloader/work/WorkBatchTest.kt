package dev.bunnyloader.work

import dev.bunnyloader.work.WorkBatch.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkBatchTest {
    @Test fun theBarCountsWhatAlreadyFinished() {
        val batch = WorkBatch()
        assertEquals(0f, batch.progress, 0f)
        batch.update("a", "A", State.DOWNLOADING, 0.5f)
        batch.update("b", "B", State.WAITING)
        assertEquals(0.25f, batch.progress, 0.001f)
        batch.update("a", "A", State.INSTALLED, message = "done")
        assertEquals(0.5f, batch.progress, 0.001f)
        assertEquals(listOf("B"), batch.active.map { it.title })
        assertEquals(listOf("done"), batch.finished.map { it.message })
    }

    @Test fun aNewBatchForgetsTheOldOne() {
        val batch = WorkBatch()
        batch.update("a", "A", State.DOWNLOADING, 1f)
        batch.update("a", "A", State.INSTALLED)
        batch.update("b", "B", State.WAITING)
        assertFalse("a" in batch)
        assertTrue("b" in batch)
        assertEquals(0f, batch.progress, 0f)
    }

    @Test fun anUnansweredOneStaysInTheNextBatch() {
        val batch = WorkBatch()
        batch.update("a", "A", State.IMPORTING, 0.5f)
        batch.update("a", "A", State.ASKING)
        batch.update("b", "B", State.WAITING)
        assertEquals(listOf("A"), batch.asking.map { it.title })
        batch.update("a", "A", State.INSTALLED)
        batch.update("b", "B", State.INSTALLED)
        assertEquals(2, batch.finished.size)
        batch.update("c", "C", State.WAITING)
        assertFalse("a" in batch)
    }

    @Test fun onlySmallKnownSizesSkipTheNotification() {
        val mb = 1024L * 1024
        assertEquals(listOf(true, true, false, false, true, true),
            listOf(-1, 0, 1, 5 * mb - 1, 5 * mb, 400 * mb).map { WorkBatch.worthNotice(it) })
    }

    @Test fun removingTellsOnlyWhenSomethingLeft() {
        var changes = 0
        val batch = WorkBatch { changes++ }
        batch.update("a", "A", State.WAITING)
        batch.remove("a")
        batch.remove("a")
        assertEquals(2, changes)
        assertTrue(batch.active.isEmpty() && batch.finished.isEmpty())
    }
}

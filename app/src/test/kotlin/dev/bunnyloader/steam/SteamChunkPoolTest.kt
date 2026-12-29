package dev.bunnyloader.steam

import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamChunkPoolTest {
    @Test fun runsEveryItemOnceInParallelUpToTheLimit() {
        val running = AtomicInteger()
        val peak = AtomicInteger()
        val seen = ConcurrentHashMap.newKeySet<Int>()
        var ticks = 0
        SteamChunkPool.run((1..40).toList(), onTick = { if (it != null) ticks++ }) { item, _ ->
            peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            Thread.sleep(10)
            assertTrue(seen.add(item))
            running.decrementAndGet()
        }
        assertEquals(40, seen.size)
        assertEquals(40, ticks)
        assertTrue("peak ${peak.get()}", peak.get() in 2..SteamChunkPool.WORKERS)
    }

    @Test fun emptyListEnds() = SteamChunkPool.run(emptyList<Int>(), onTick = {}) { _, _ -> }

    @Test fun cancellingStopsTheQueueAndWaitsForTheWorkers() {
        val started = AtomicInteger()
        val finished = AtomicInteger()
        assertThrows(CancellationException::class.java) {
            SteamChunkPool.run((1..200).toList(), onTick = { throw CancellationException() }) { _, _ ->
                started.incrementAndGet()
                try { Thread.sleep(20) } finally { finished.incrementAndGet() }
            }
        }
        assertTrue("started ${started.get()}", started.get() < 20)
        assertEquals(started.get(), finished.get())
    }

    @Test fun cancelIsSeenWhileAChunkIsStuck() {
        assertThrows(CancellationException::class.java) {
            SteamChunkPool.run(listOf(1), onTick = { if (it == null) throw CancellationException() }) { _, stopped ->
                while (!stopped()) runCatching { Thread.sleep(20) }
            }
        }
    }

    @Test fun aFailedChunkKeepsItsOwnError() {
        val error = assertThrows(SteamWorkshop.SteamException::class.java) {
            SteamChunkPool.run((1..50).toList(), onTick = {}) { item, _ ->
                if (item == 3) throw SteamWorkshop.SteamException("chunk 3")
            }
        }
        assertEquals("chunk 3", error.message)
    }
}

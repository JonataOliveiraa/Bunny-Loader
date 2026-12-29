package dev.bunnyloader.work

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageDownloadsTest {
    /** Each package downloads until [open] lets it go. */
    private class FakeStore {
        val open = ConcurrentHashMap.newKeySet<String>()
        val level = ConcurrentHashMap<String, Float>()
        val fetches = mutableListOf<String>()
        val running = AtomicInteger()
        val peak = AtomicInteger()
        val discarded = mutableListOf<String>()
        val answers = mutableMapOf<String, CompletableDeferred<String?>>()
        val broken = mutableSetOf<String>()

        fun pack(id: String, title: String = id, bytes: Long = 0) = object : PackageSource {
            override val id = id
            override val title = title
            override val size = bytes

            override fun fetch(onProgress: (Float) -> Unit) {
                synchronized(fetches) { fetches += id }
                peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                try {
                    while (id !in open) {
                        onProgress(level[id] ?: 0f)
                        Thread.sleep(2)
                    }
                    if (id in broken) throw IllegalStateException("store $id")
                } finally {
                    running.decrementAndGet()
                }
            }

            override suspend fun install(onAsk: () -> Unit): String? {
                val answer = answers[id] ?: return "ok $title"
                onAsk()
                return answer.await()
            }

            override fun discard() { discarded += id }
        }
    }

    private fun test(slots: Int = 3, body: suspend CoroutineScope.(FakeStore, PackageDownloads, WorkBatch) -> Unit) =
        runBlocking {
            val batch = WorkBatch()
            withTimeout(20_000) { body(FakeStore(), PackageDownloads(this@runBlocking, batch, slots), batch) }
            coroutineContext.cancelChildren()
        }

    private suspend fun until(condition: () -> Boolean) { while (!condition()) delay(2) }

    @Test fun eachPackShowsItsOwnProgress() = test { store, downloads, batch ->
        downloads.start(store.pack("a", "A"))
        downloads.start(store.pack("b", "B"))
        assertNull(downloads["c"])
        store.level["a"] = 0.25f
        store.level["b"] = 0.75f
        until { downloads["a"] == PackageDownload.Downloading(0.25f) && downloads["b"] == PackageDownload.Downloading(0.75f) }
        assertEquals(0.5f, batch.progress, 0.001f)
        assertNull(downloads["c"])

        store.open += "b"
        until { downloads["b"] == PackageDownload.Finished("ok B", true) }
        assertTrue(downloads["a"] is PackageDownload.Downloading)
        assertEquals(listOf("A"), batch.active.map { it.title })
        store.open += "a"
        until { downloads["a"] == PackageDownload.Finished("ok A", true) }
        assertTrue(batch.active.isEmpty())
        assertEquals(2, batch.finished.size)
    }

    @Test fun onlyAFewDownloadAtOnceAndTheRestWait() = test(slots = 2) { store, downloads, _ ->
        val ids = listOf("a", "b", "c", "d")
        for (id in ids) downloads.start(store.pack(id, id))
        until { store.running.get() == 2 }
        delay(30)
        assertEquals(listOf("c", "d"), ids.filter { downloads[it] == PackageDownload.Waiting })
        store.open += ids
        until { ids.all { downloads[it] is PackageDownload.Finished } }
        assertEquals(2, store.peak.get())
        assertEquals(ids, store.fetches.sorted())
    }

    @Test fun cancellingOneLeavesTheOthersAlone() = test(slots = 2) { store, downloads, batch ->
        for (id in listOf("a", "b", "c")) downloads.start(store.pack(id, id))
        until { store.running.get() == 2 }
        downloads.cancel("a")
        assertNull(downloads["a"])
        until { downloads["c"] is PackageDownload.Downloading }
        assertTrue(downloads["b"] is PackageDownload.Downloading)
        assertEquals(listOf("a"), store.discarded)
        assertEquals(2, batch.active.size)
        downloads.cancelAll()
        assertTrue(batch.active.isEmpty())
        until { store.running.get() == 0 }
    }

    @Test fun aCancelledPackCanStartAgain() = test { store, downloads, _ ->
        downloads.start(store.pack("a", "A"))
        until { store.running.get() == 1 }
        downloads.cancel("a")
        downloads.start(store.pack("a", "A"))
        downloads.start(store.pack("a", "A"))
        store.open += "a"
        until { downloads["a"] is PackageDownload.Finished }
        assertEquals(listOf("a", "a"), store.fetches)
        assertEquals(1, store.peak.get())
    }

    @Test fun aFailureStaysOnItsOwnPack() = test { store, downloads, batch ->
        store.broken += "a"
        store.open += listOf("a", "b")
        downloads.start(store.pack("a", "A"))
        downloads.start(store.pack("b", "B"))
        until { downloads["a"] is PackageDownload.Finished && downloads["b"] is PackageDownload.Finished }
        assertFalse((downloads["a"] as PackageDownload.Finished).ok)
        assertTrue((downloads["b"] as PackageDownload.Finished).ok)
        assertEquals(listOf(WorkBatch.State.FAILED, WorkBatch.State.INSTALLED), batch.finished.map { it.state })
        store.broken.clear()
        downloads.start(store.pack("a", "A"))
        until { (downloads["a"] as? PackageDownload.Finished)?.ok == true }
    }

    @Test fun aQuestionDoesNotHoldTheOthersNorTheNotification() = test(slots = 1) { store, downloads, batch ->
        val answer = CompletableDeferred<String?>()
        store.answers["a"] = answer
        store.open += listOf("a", "b")
        downloads.start(store.pack("a", "A"))
        downloads.start(store.pack("b", "B"))
        until { downloads["b"] is PackageDownload.Finished }
        assertEquals(PackageDownload.Installing, downloads["a"])
        assertTrue(batch.active.isEmpty())
        assertTrue(batch.finished.any { it.state == WorkBatch.State.ASKING })
        downloads.cancel("a") // too late, it waits for the answer
        assertEquals(PackageDownload.Installing, downloads["a"])
        answer.complete(null)
        until { downloads["a"] == null }
        assertEquals(listOf("B"), batch.finished.map { it.title })
    }

    @Test fun smallPackagesRunWithoutTheNotification() = test { store, downloads, batch ->
        val limit = 5L * 1024 * 1024
        store.open += "small"
        downloads.start(store.pack("small", bytes = limit - 1))
        assertTrue(downloads.busy)
        assertTrue(batch.active.isEmpty())
        downloads.start(store.pack("big", bytes = limit))
        until { downloads["small"] is PackageDownload.Finished && downloads["big"] is PackageDownload.Downloading }
        assertEquals(listOf("big"), batch.active.map { it.title })
        assertTrue(batch.finished.isEmpty())
        store.open += "big"
        until { !downloads.busy }
        assertEquals(listOf("big"), batch.finished.map { it.title })
    }
}

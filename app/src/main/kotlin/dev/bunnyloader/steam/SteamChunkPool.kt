package dev.bunnyloader.steam

import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal object SteamChunkPool {
    const val WORKERS = 4

    /** [onTick] runs on the caller's thread, w/ null while waiting; throwing there stops everything. */
    fun <T> run(items: List<T>, onTick: (T?) -> Unit, work: (T, stopped: () -> Boolean) -> Unit) {
        val pool = Executors.newFixedThreadPool(WORKERS)
        try {
            val results = ExecutorCompletionService<T>(pool)
            for (item in items) results.submit { work(item, pool::isShutdown); item }
            var left = items.size
            while (left > 0) {
                val done = results.poll(500, TimeUnit.MILLISECONDS)
                if (done == null) {
                    onTick(null)
                    continue
                }
                left--
                onTick(try { done.get() } catch (e: ExecutionException) { throw e.cause ?: e })
            }
        } finally {
            // wait: the caller deletes the folder the workers write to
            pool.shutdownNow()
            pool.awaitTermination(1, TimeUnit.MINUTES)
        }
    }
}

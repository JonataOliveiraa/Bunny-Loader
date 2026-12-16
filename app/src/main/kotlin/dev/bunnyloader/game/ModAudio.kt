package dev.bunnyloader.game

import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.SoundPool
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object ModAudio {
    private const val TAG = "BunnyLoader"

    private val loaded: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val failed: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val durations = ConcurrentHashMap<Int, Int>()

    private val metadata by lazy {
        Executors.newSingleThreadExecutor { task -> Thread(task, "bl-sfx-metadata").apply { isDaemon = true } }
    }

    private val effects by lazy {
        SfxQueue(object : SfxQueue.Backend {
            override fun play(id: Int, left: Float, right: Float, rate: Float) = pool.play(id, left, right, 1, 0, rate)
            override fun stop(stream: Int) = pool.stop(stream)
            override fun pause() { if (poolCreated) pool.autoPause() }
            override fun resume() { if (poolCreated) pool.autoResume() }
        })
    }

    @Volatile private var poolCreated = false

    private val pool: SoundPool by lazy {
        poolCreated = true
        SoundPool.Builder()
            .setMaxStreams(32)
            .setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_SONIFICATION))
            .build()
            .apply {
                setOnLoadCompleteListener { _, id, status ->
                    if (status == 0) loaded += id else failed += id
                }
            }
    }

    private fun attributes(content: Int): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(content)
            .build()

    @JvmStatic
    fun load(path: String): Int {
        val id = pool.load(path, 1)
        if (id > 0) metadata.execute { durations[id] = durationOf(path) }
        return id
    }

    @JvmStatic
    fun state(id: Int): Int = when (id) {
        in loaded -> 1
        in failed -> -1
        else -> 0
    }

    @JvmStatic
    fun duration(id: Int): Int = durations[id] ?: 0

    @JvmStatic
    fun play(id: Int, left: Float, right: Float, rate: Float): Int =
        if (id in loaded) pool.play(id, left, right, 1, 0, rate) else 0

    @JvmStatic
    fun stop(stream: Int) {
        if (poolCreated) pool.stop(stream)
    }

    @JvmStatic
    fun enqueue(group: Int, id: Int, left: Float, right: Float, rate: Float, max: Int, ignore: Boolean): Int {
        if (id !in loaded) return 0
        return effects.enqueue(group, id, left, right, rate, duration(id), max, ignore)
    }

    @JvmStatic
    fun cancel(handle: Int) = effects.stop(handle)

    @JvmStatic
    fun playbackState(handle: Int): Int = effects.state(handle)

    @JvmStatic
    fun activeSound(group: Int): Int = effects.active(group)

    @JvmStatic
    fun queueStats(): String = effects.stats()

    private fun durationOf(path: String): Int {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toIntOrNull() ?: 0
        } catch (e: Exception) {
            0
        } finally {
            r.release()
        }
    }

    private val players = HashMap<Int, MediaPlayer>()

    private val music: MusicQueue by lazy {
        MusicQueue(object : MusicQueue.Backend {
            override fun prepare(id: Int, path: String) {
                val p = MediaPlayer()
                players[id] = p
                p.setAudioAttributes(attributes(AudioAttributes.CONTENT_TYPE_MUSIC))
                p.setDataSource(path)
                p.isLooping = true
                p.setOnPreparedListener { music.onPrepared(id) }
                p.setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "mod music $id ($path): error $what/$extra")
                    music.onFailed(id)
                    true
                }
                p.prepareAsync()
            }

            override fun volume(id: Int, value: Float) = players.getValue(id).setVolume(value, value)
            override fun start(id: Int) = players.getValue(id).start()
            override fun pause(id: Int) = players.getValue(id).pause()
            override fun rewind(id: Int) = players.getValue(id).seekTo(0)
            override fun failed(id: Int, error: Exception) {
                Log.e(TAG, "mod music $id: ${error.message}")
            }
        })
    }

    @JvmStatic
    fun musicRegister(path: String): Int = music.register(path)

    @JvmStatic
    fun musicVolume(id: Int, volume: Float) = music.setVolume(id, volume)

    @JvmStatic
    fun musicState(id: Int): Int = music.state(id)

    @JvmStatic
    fun pauseAll() {
        effects.pause()
        music.pause()
    }

    @JvmStatic
    fun resumeAll() {
        effects.resume()
        music.resume()
    }
}

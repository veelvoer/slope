package be.veelvoer.slope.service

import be.veelvoer.slope.data.Repo
import be.veelvoer.slope.domain.classify.SyntheticTracks
import kotlinx.coroutines.*
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.sin

/** Replays a realistic synthetic day through the real classification + storage pipeline (no GPS needed). */
@Singleton
class DemoPlayer @Inject constructor(private val engine: RecorderEngine, private val repo: Repo) {
    private var job: Job? = null
    val running get() = job?.isActive == true

    fun start(scope: CoroutineScope, speedFactor: Int = 40, onDone: (Long) -> Unit = {}) {
        if (running || engine.live.value.recording) return
        job = scope.launch(Dispatchers.Default) {
            val (samples, _) = SyntheticTracks.demoDay()
            val now = System.currentTimeMillis()
            val sid = repo.createSession(now - samples.size * 1000L, demo = true)
            engine.begin(sid, now - samples.size * 1000L, demo = true, resume = false)
            val shift = now - samples.size * 1000L - samples.first().timeMs
            for ((i, s) in samples.withIndex()) {
                if (!isActive) break
                val moving = (s.speedMps ?: 0f) > 4f
                val g = 1f + (if (moving) abs(sin(i / 3.0)).toFloat() * 0.9f else 0f)
                val air = if (moving && i % 97 == 0) 400 else 0
                engine.onSample(s.copy(timeMs = s.timeMs + shift), Extras(g, air, if (air > 0) 1 else 0, if (moving) 1 else 0, 90 - i / 400, 0))
                if (i % speedFactor == 0) delay(25)
            }
            val id = engine.end(now)
            withContext(Dispatchers.Main) { onDone(id) }
        }
    }
    fun cancel() { job?.cancel() }
}

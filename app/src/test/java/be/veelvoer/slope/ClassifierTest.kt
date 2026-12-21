package be.veelvoer.slope

import be.veelvoer.slope.domain.*
import be.veelvoer.slope.domain.classify.*
import be.veelvoer.slope.domain.classify.SyntheticTracks.lift
import be.veelvoer.slope.domain.classify.SyntheticTracks.liftDown
import be.veelvoer.slope.domain.classify.SyntheticTracks.pause
import be.veelvoer.slope.domain.classify.SyntheticTracks.queue
import be.veelvoer.slope.domain.classify.SyntheticTracks.ride
import be.veelvoer.slope.domain.classify.SyntheticTracks.traverse
import be.veelvoer.slope.domain.classify.SyntheticTracks.walkUp
import org.junit.Assert.*
import org.junit.Test

class ClassifierTest {
    private fun run(phases: List<Phase>): Pair<List<ActivityState>, List<String>> {
        val (samples, labels) = SyntheticTracks.generate(phases)
        val c = ActivityClassifier()
        return samples.map { c.update(it).state } to labels
    }

    private fun accuracy(phases: List<Phase>): Double {
        val (pred, labels) = run(phases)
        return pred.indices.count { pred[it].name == labels[it] }.toDouble() / pred.size
    }

    @Test fun fullCycleAccuracy() {
        val acc = accuracy(listOf(pause(60), queue(60), lift(300), pause(30), ride(150), pause(40), lift(300), ride(150)))
        assertTrue("accuracy $acc", acc > 0.92)
    }

    @Test fun demoDayAccuracy() {
        val (samples, labels) = SyntheticTracks.demoDay()
        val c = ActivityClassifier()
        val pts = samples.map { sm -> val k = c.update(sm)
            TrackPoint(sm.timeMs, sm.lat, sm.lon, sm.altitudeM!!, sm.speedMps ?: 0f, sm.vibration, 1f, k.state, k.confidence) }
        val st = MutableList(pts.size) { ActivityState.PAUSE }
        Segmenter.build(pts).forEach { sg -> for (i in sg.startIdx..sg.endIdx) st[i] = sg.state }
        val acc = st.indices.count { st[it].name == labels[it] }.toDouble() / samples.size
        val conf = HashMap<String, Int>(); for (i in st.indices) if (st[i].name != labels[i]) conf.merge("${labels[i]}->${st[i]}", 1, Int::plus)
        println("DEMO acc=$acc $conf")
        assertTrue("accuracy $acc", acc > 0.9)
    }

    @Test fun walkingUphillIsNotALift() {
        val (pred, _) = run(listOf(pause(30), walkUp(180)))
        assertEquals(0, pred.count { it == ActivityState.LIFT })
    }

    @Test fun ridingLiftDownIsNotARide() {
        val (pred, _) = run(listOf(pause(30), liftDown(200)))
        assertEquals(0, pred.count { it == ActivityState.RIDE })
    }

    @Test fun flatLiftSectionIsLift() {
        val (pred, _) = run(listOf(Phase("LIFT", 120, 4.2f, 0f, 0.2f)))
        assertTrue(pred.takeLast(90).all { it == ActivityState.LIFT })
    }

    @Test fun harshDayAccuracy() {
        val (samples, labels) = SyntheticTracks.harshDay()
        val c = ActivityClassifier()
        val pred = samples.map { c.update(it).state }
        val acc = pred.indices.count { pred[it].name == labels[it] }.toDouble() / pred.size
        val conf = HashMap<String, Int>()
        for (i in pred.indices) if (pred[i].name != labels[i]) conf.merge("${labels[i]}->${pred[i]}", 1, Int::plus)
        println("HARSH acc=$acc $conf")
        assertTrue("accuracy $acc $conf", acc > 0.88) // stopped chairs (35 s) are physically identical to standing; accepted
    }

    @Test fun queueShuffleStaysPause() {
        val (pred, _) = run(listOf(queue(240)))
        assertTrue(pred.none { it != ActivityState.PAUSE })
    }

    @Test fun gpsDropoutInGondolaStaysLift() {
        val (pred, _) = run(listOf(pause(30), lift(120), lift(120, gps = false), lift(60)))
        val mid = pred.subList(190, 270)
        assertTrue(mid.all { it == ActivityState.LIFT })
    }

    @Test fun traverseKeepsRide() {
        val (pred, _) = run(listOf(ride(60), traverse(40), ride(60)))
        assertTrue(pred.subList(20, 160).all { it == ActivityState.RIDE })
    }

    @Test fun shortStopMergesIntoOneRun() {
        val (samples, _) = SyntheticTracks.generate(listOf(lift(300), ride(80), pause(20), ride(80), pause(60)))
        val c = ActivityClassifier()
        val pts = samples.map { s ->
            val k = c.update(s)
            TrackPoint(s.timeMs, s.lat, s.lon, s.altitudeM!!, s.speedMps ?: 0f, s.vibration, 1f, k.state, k.confidence)
        }
        val segs = Segmenter.build(pts)
        assertEquals(1, segs.count { it.state == ActivityState.RIDE })
        assertEquals(1, segs.count { it.state == ActivityState.LIFT })
    }

    @Test fun confidenceInRange() {
        val (samples, _) = SyntheticTracks.demoDay()
        val c = ActivityClassifier()
        samples.forEach { val k = c.update(it); assertTrue(k.confidence in 0f..1f) }
    }
}

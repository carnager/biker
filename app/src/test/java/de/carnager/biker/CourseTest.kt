package de.carnager.biker

import org.junit.Assert.*
import org.junit.Test

class CourseTest : GermanTest() {
    private val point=Position(7.15,51.26)
    private fun fix(t:Long,bearing:Double?,speed:Double=5.0)=Fix(point,4.0,t*1000,bearing,speed,5.0)
    @Test fun displayRotationAndDeclination() {
        val matrix=floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f)
        for(rotation in 0..3) assertEquals(rotation*90.0,screenHeading(matrix,rotation,0f)!!,.001)
        assertEquals(357.0,screenHeading(matrix,0,-3f)!!,.001)
        assertNull(screenHeading(FloatArray(9),0,3f))
    }
    @Test fun holdBriefCourseGapsButDropStaleDirection() {
        val tracker=CourseTracker()
        tracker.update(fix(1,270.0))
        assertEquals(270.0,tracker.update(fix(3,null))!!,.01)
        assertNull(tracker.update(fix(8,null)))
    }
    @Test fun crossNorthWithoutSpin() {
        val tracker=CourseTracker()
        assertEquals(357.0,tracker.update(fix(1,357.0))!!,.001)
        val result=tracker.update(fix(2,5.0))!!
        assertTrue(kotlin.math.abs(bearingDelta(result,0.0))<2)
        assertEquals(result,tracker.update(fix(3,1.0))!!,.001)
        assertEquals(-2.0,bearingDelta(1.0,359.0),.001)
    }
    @Test fun aStopEndsTheHoldOnThePreviousDirection() {
        val tracker=CourseTracker()
        tracker.update(fix(1,270.0))
        assertNull(tracker.update(fix(2,null,0.0)))
        assertNull(tracker.update(fix(3,null)))
        assertEquals(270.0,tracker.update(fix(4,270.0))!!,.01)
    }
    @Test fun stopJitterAndReversals() {
        val tracker=CourseTracker()
        tracker.update(fix(0,90.0))
        assertNull(tracker.update(fix(1,270.0,0.3)))
        assertNull(tracker.update(fix(2,160.0,1.7)))
        assertNull(tracker.update(fix(3,260.0)))
        assertEquals(90.0,tracker.update(fix(4,91.0))!!,.001)
        assertNull(tracker.update(fix(5,270.0)))
        assertEquals(269.0,tracker.update(fix(6,269.0))!!,.001)
        assertEquals(90.0,tracker.update(fix(30,90.0))!!,.001)
    }
    @Test fun rejectUncertainCourseUseRealDisplacement() {
        val tracker=CourseTracker()
        assertNull(tracker.update(fix(0,150.0).copy(bearingAccuracy=60.0)))
        assertNull(tracker.update(fix(1,145.0).copy(accuracy=45.0)))
        assertNull(tracker.update(fix(2,null).copy(position=point.copy(lon=7.15004))))
        assertEquals(90.0,tracker.update(fix(4,null).copy(position=point.copy(lon=7.1503)))!!,.01)
        assertEquals(90.0,Position(179.999,0.0).bearingTo(Position(-179.999,0.0)),.01)
    }
    private fun at(m:Int)=point.copy(lat=point.lat+m/111250.0)
    private val route=Route(listOf(at(0),at(300),at(340),at(500)),500,100,
        listOf(Turn(1,"←","Links"),Turn(2,"→","Rechts")))
    @Test fun savedManeuversSurviveMissingMapsAndGraph() {
        val nav=Navigator(route)
        val result=nav.update(Fix(at(220),5.0,1000))
        assertEquals(80,result.distance)
        assertEquals("Rechts",result.then?.text)
        assertEquals(40,result.thenMeters)
        assertEquals(.44,nav.fraction,.001)
        val off=nav.update(Fix(point.copy(lon=7.16),4.0,2000))
        assertFalse(off.reroute)
        assertTrue(off.needsRoads)
        assertEquals(.44,nav.fraction,.001)
    }
    @Test fun actionCueAdaptsToSpeed() {
        fun cue(speed:Double)=Navigator(route).update(Fix(at(265),4.0,1000,0.0,speed)).announcement
        assertEquals("Links, dann rechts",cue(10.0))
        assertTrue(cue(3.0)!!.startsWith("In "))
    }
}

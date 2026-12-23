package com.pczumbel.navigator.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteServiceTest {
    /** brouter.de reports overload as a 400, like a genuinely bad request. */
    @Test fun tellsOverloadFromABadRequest() {
        assertTrue(RouteService.isOverload(400, "operation killed by thread-priority-watchdog after 0 seconds"))
        assertTrue(RouteService.isOverload(503, ""))
        assertFalse(RouteService.isOverload(400, "from-position not mapped in existing datafile"))
    }
}

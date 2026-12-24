package hk.xbu.mcdl

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberStormTest {
    @Test fun onlyCorrectAscendingTapsAdvance() {
        var next = 1
        for (n in 1..25) {
            assertEquals(n, numberStormNext(next, n + 1))
            next = numberStormNext(next, n)
            assertEquals(n + 1, next)
        }
        assertEquals(26, numberStormNext(next, 26))
        assertEquals(26, numberStormNext(next, 25))
    }
}

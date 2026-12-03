package seyir.app

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UiRecoveryTest {
    @Test
    fun `isFatalVmError detects direct and nested OutOfMemoryError safely`() {
        assertTrue(isFatalVmError(OutOfMemoryError("heap")))
        assertTrue(isFatalVmError(RuntimeException("wrapper", OutOfMemoryError("heap"))))
        assertFalse(isFatalVmError(IllegalStateException("normal ui error")))

        val cyclicA = RuntimeException("a")
        val cyclicB = RuntimeException("b", cyclicA)
        cyclicA.initCause(cyclicB)
        assertFalse(isFatalVmError(cyclicA))
    }
}

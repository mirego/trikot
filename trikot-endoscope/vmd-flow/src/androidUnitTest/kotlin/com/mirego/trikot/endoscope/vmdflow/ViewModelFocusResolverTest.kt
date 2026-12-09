package com.mirego.trikot.endoscope.vmdflow

import kotlin.test.Test
import kotlin.test.assertNull

class ViewModelFocusResolverTest {
    private val resolve = viewModelFocusResolver()

    @Test
    fun aValueThatIsNotATrikotControllerHasNoViewModel() {
        assertNull(resolve(Any()))
        assertNull(resolve("a plain string"))
        assertNull(resolve(listOf(1, 2, 3)))
    }
}

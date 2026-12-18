package com.mirego.trikot.endoscope.vmdflow

import com.mirego.trikot.viewmodels.declarative.controller.VMDNavigationDelegate
import com.mirego.trikot.viewmodels.declarative.controller.VMDViewModelController
import com.mirego.trikot.viewmodels.declarative.controller.ViewModelActivity
import com.mirego.trikot.viewmodels.declarative.controller.ViewModelFragment
import com.mirego.trikot.viewmodels.declarative.viewmodel.VMDViewModelImpl
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ViewModelFocusResolverTest {
    private class Controller : VMDViewModelController<VMDViewModelImpl, VMDNavigationDelegate>() {
        override val viewModel = VMDViewModelImpl(viewModelScope)
    }

    @Test
    fun resolvesBothHosts() {
        val controller = Controller()
        val activity = object : ViewModelActivity<Controller, VMDViewModelImpl, VMDNavigationDelegate>() {
            override val viewModelController = controller
        }
        val fragment = object : ViewModelFragment<Controller, VMDViewModelImpl, VMDNavigationDelegate>() {
            override val viewModelController = controller
        }
        assertSame(controller.viewModel, resolve(activity))
        assertSame(controller.viewModel, resolve(fragment))
    }

    private val resolve = viewModelFocusResolver()

    @Test
    fun aValueThatIsNotATrikotControllerHasNoViewModel() {
        assertNull(resolve(Any()))
        assertNull(resolve("a plain string"))
        assertNull(resolve(listOf(1, 2, 3)))
    }
}

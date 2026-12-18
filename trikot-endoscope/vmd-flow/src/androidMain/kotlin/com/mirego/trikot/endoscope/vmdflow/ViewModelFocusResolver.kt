package com.mirego.trikot.endoscope.vmdflow

import com.mirego.trikot.viewmodels.declarative.controller.ViewModelActivity
import com.mirego.trikot.viewmodels.declarative.controller.ViewModelFragment

public fun viewModelFocusResolver(): (Any) -> Any? = ::resolveViewModelFocus

private fun resolveViewModelFocus(target: Any): Any? =
    when (target) {
        is ViewModelActivity<*, *, *> -> target.viewModel
        is ViewModelFragment<*, *, *> -> target.viewModelController.viewModel
        else -> null
    }

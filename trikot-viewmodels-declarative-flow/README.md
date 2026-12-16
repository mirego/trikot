# Trikot.viewmodels.declarative-flow

[EXPERIMENTAL] MVVM toolset for declarative UI frameworks such as SwiftUI and Jetpack Compose that works well with coroutines

## Swift extensions

The Swift side of this module is distributed by the `trikotSwiftExtensions` Gradle plugin (module key
`viewmodels-declarative-flow-swiftui`); it is copied into the consuming app at build time.

### Endoscope focus hooks (Debug only)

`swift-extensions/swiftui/Endoscope/ViewModelViewController+Endoscope.swift` lets a platform-driven app feed
Endoscope's focus registry from its SwiftUI screens. The file is compiled only when the `ENDOSCOPE` compilation
condition is set, so a Release build never links those symbols.

Swift cannot override `viewDidAppear` in an extension, so the app's controller calls the two hooks:

```swift
open override func viewDidAppear(_ animated: Bool) {
    super.viewDidAppear(animated)
    #if ENDOSCOPE
    endoscopeDidAppear(EndoscopeIos.shared.focus().didAppear)
    #endif
}

open override func viewDidDisappear(_ animated: Bool) {
    super.viewDidDisappear(animated)
    #if ENDOSCOPE
    endoscopeDidDisappear(EndoscopeIos.shared.focus().didDisappear)
    #endif
}
```

Here `EndoscopeIos` is the app’s debug-only Kotlin bridge. Pass your registry’s bound methods instead if you export it directly.
A non-modal root has no back action. Pushed controllers pop and dismissible presentations dismiss. On Android the equivalent is
`viewModelFocusResolver()` from `trikot-endoscope/vmd-flow`, passed to `EndoscopeActivityTracker`.

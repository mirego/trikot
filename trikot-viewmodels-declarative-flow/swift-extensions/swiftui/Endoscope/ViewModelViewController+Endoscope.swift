#if ENDOSCOPE
import UIKit
import TRIKOT_FRAMEWORK_NAME

extension ViewModelViewController {
    public func endoscopeDidAppear() {
        Endoscope.shared.focus.didAppear(
            key: endoscopeFocusKey,
            vm: viewModelController.viewModel as Any,
            backAction: { [weak self] in self?.endoscopeGoBack() }
        )
    }

    public func endoscopeDidDisappear() {
        Endoscope.shared.focus.didDisappear(key: endoscopeFocusKey)
    }

    private var endoscopeFocusKey: String {
        "view-model-controller-\(ObjectIdentifier(self).hashValue)"
    }

    private func endoscopeGoBack() {
        if let navigationController, navigationController.viewControllers.first != self {
            navigationController.popViewController(animated: true)
        } else {
            dismiss(animated: true)
        }
    }
}
#endif

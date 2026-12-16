#if ENDOSCOPE
import UIKit
import TRIKOT_FRAMEWORK_NAME

extension ViewModelViewController {
    public func endoscopeDidAppear(_ notify: (String, Any, (() -> Void)?) -> Void) {
        notify(endoscopeFocusKey, viewModelController.viewModel, endoscopeBackAction)
    }

    public func endoscopeDidDisappear(_ notify: (String) -> Void) {
        notify(endoscopeFocusKey)
    }

    private var endoscopeFocusKey: String {
        "view-model-controller-\(ObjectIdentifier(self))"
    }

    private var endoscopeBackAction: (() -> Void)? {
        if let navigationController, navigationController.topViewController === self,
           navigationController.viewControllers.count > 1 {
            return { [weak self] in
                guard let self, let navigation = self.navigationController,
                      navigation.topViewController === self else { return }
                navigation.popViewController(animated: true)
            }
        }
        let host = navigationController ?? self
        guard host.presentingViewController != nil, !host.isModalInPresentation else { return nil }
        return { [weak host] in host?.dismiss(animated: true) }
    }
}
#endif

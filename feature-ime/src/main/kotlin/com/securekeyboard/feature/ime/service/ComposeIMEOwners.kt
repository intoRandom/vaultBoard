// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/service/ComposeIMEOwners.kt

package com.securekeyboard.feature.ime.service

import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * InputMethodService has no built-in Lifecycle/ViewModelStore/SavedStateRegistry owner (unlike
 * ComponentActivity), which ComposeView requires. This provides the minimal manual wiring —
 * standard pattern for Compose-in-IME, no third party libs (section 11).
+ *
+ * Also provides a dummy OnBackPressedDispatcherOwner: MenuScreen's BackHandler requires one to be
+ * present in the tree (throws otherwise) — this dispatcher just never receives system back events
+ * from within the IME, so BackHandler effectively becomes a no-op here, and the visual back arrow
+ * (onBack callback) remains the only way to close a MenuScreen-based panel in this context.
 */
class ComposeIMEOwners : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
	override val onBackPressedDispatcher: OnBackPressedDispatcher =
        OnBackPressedDispatcher()

    fun onCreate() {
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun onStart() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onStop() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
    }

    /** Attaches all three owners to the given root view's ViewTree. */
    fun attachTo(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
		view.setViewTreeOnBackPressedDispatcherOwner(this)
    }
}

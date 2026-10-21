package androidx.hilt.lifecycle.viewmodel.compose

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.familyplanner.desktop.LocalViewModelFactory

/**
 * Équivalent bureau de `hiltViewModel()` (Android uniquement), même signature : le ViewModel est
 * construit par la fabrique de [com.familyplanner.desktop.DesktopAppGraph].
 */
@Composable
inline fun <reified VM : ViewModel> hiltViewModel(
    viewModelStoreOwner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current) {
        "Aucun ViewModelStoreOwner fourni par la fenêtre"
    },
    key: String? = null
): VM = viewModel(viewModelStoreOwner = viewModelStoreOwner, key = key, factory = LocalViewModelFactory.current)

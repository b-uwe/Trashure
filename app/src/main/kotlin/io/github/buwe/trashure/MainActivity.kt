package io.github.buwe.trashure

import android.app.ActivityManager
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.buwe.trashure.photos.ActivityManagerAppDataReset
import io.github.buwe.trashure.photos.ContentResolverThumbnailLoader
import io.github.buwe.trashure.photos.FileSortingStore
import io.github.buwe.trashure.photos.MediaStorePhotoLibrary
import io.github.buwe.trashure.photos.MediaStorePhotoTrash
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.SharedPreferencesAskedStore
import io.github.buwe.trashure.photos.hasPhotoAccess
import io.github.buwe.trashure.photos.showsPhotoRationale
import io.github.buwe.trashure.ui.photos.PhotoAccessRoute
import io.github.buwe.trashure.ui.theme.TrashureTheme
import kotlinx.coroutines.Dispatchers

class MainActivity : ComponentActivity() {
    // The ViewModel outlives the Activity, so it only gets application-scoped objects.
    private val photoAccessViewModel: PhotoAccessViewModel by viewModels {
        viewModelFactory {
            initializer {
                PhotoAccessViewModel(
                    photoLibrary = MediaStorePhotoLibrary(application.contentResolver),
                    askedStore =
                        SharedPreferencesAskedStore(application.getSharedPreferences(PREFERENCES, MODE_PRIVATE)),
                    ioDispatcher = Dispatchers.IO,
                    sortingStore = FileSortingStore(application.filesDir.resolve(SORTING_FILE)),
                    photoTrash = MediaStorePhotoTrash(application.contentResolver),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark, so the system bars always get light icons, whatever the system mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val appDataReset = ActivityManagerAppDataReset(getSystemService(ActivityManager::class.java))
        val thumbnailLoader = ContentResolverThumbnailLoader(contentResolver, Dispatchers.IO)
        setContent {
            TrashureTheme {
                PhotoAccessRoute(photoAccessViewModel, appDataReset, thumbnailLoader)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Also covers the return from the system settings and the restore after process death.
        photoAccessViewModel.refresh(hasPhotoAccess(), showsPhotoRationale())
    }

    private companion object {
        const val PREFERENCES = "photo_access"
        const val SORTING_FILE = "sorting"
    }
}

package io.github.buwe.trashure.ui.photos

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.ui.CoverageExcludedDispatch

internal const val PHOTO_TILE_TAG = "photo_tile"
internal const val PHOTO_IMAGE_TAG = "photo_image"
internal const val BROKEN_IMAGE_TAG = "broken_image"

/** All photos as square tiles, in the order given (newest first). */
@Composable
fun PhotoGrid(
    photos: List<Uri>,
    loader: ThumbnailLoader,
    modifier: Modifier = Modifier,
) {
    if (photos.isEmpty()) {
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .padding(horizontal = dimensionResource(R.dimen.screen_padding_horizontal)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.grid_empty),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    val spacing = dimensionResource(R.dimen.grid_spacing)
    LazyVerticalGrid(
        columns = GridCells.Fixed(integerResource(R.integer.grid_columns)),
        modifier = modifier,
        contentPadding = WindowInsets.navigationBars.asPaddingValues(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        items(photos, key = { it }) { PhotoTile(it, loader) }
    }
}

private sealed interface Thumbnail {
    data object Loading : Thumbnail

    data object Broken : Thumbnail

    data class Loaded(
        val image: ImageBitmap,
    ) : Thumbnail
}

@Composable
private fun PhotoTile(
    uri: Uri,
    loader: ThumbnailLoader,
) {
    val sizePx = with(LocalDensity.current) { dimensionResource(R.dimen.thumbnail_request_size).roundToPx() }
    // Loads while the tile is on screen; scrolling it away cancels the load and drops the bitmap.
    val thumbnail by produceState<Thumbnail>(Thumbnail.Loading, uri, sizePx) {
        value = loader.load(uri, sizePx)?.let { Thumbnail.Loaded(it.asImageBitmap()) } ?: Thumbnail.Broken
    }
    Box(
        modifier =
            Modifier
                .aspectRatio(1f)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag(PHOTO_TILE_TAG),
        contentAlignment = Alignment.Center,
    ) {
        TileContent(thumbnail)
    }
}

@CoverageExcludedDispatch
@Composable
private fun TileContent(thumbnail: Thumbnail) {
    when (thumbnail) {
        Thumbnail.Loading -> {
            // The empty surface is the loading state: no spinner flicker for fast loads.
        }

        Thumbnail.Broken -> {
            // Decorative: the tile keeps its place, there is nothing more to say about it.
            Icon(
                painter = painterResource(R.drawable.ic_broken_image),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier
                        .size(dimensionResource(R.dimen.broken_image_icon_size))
                        .testTag(BROKEN_IMAGE_TAG),
            )
        }

        is Thumbnail.Loaded -> {
            Image(
                bitmap = thumbnail.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().testTag(PHOTO_IMAGE_TAG),
            )
        }
    }
}

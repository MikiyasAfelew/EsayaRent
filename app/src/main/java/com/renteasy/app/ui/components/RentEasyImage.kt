package com.renteasy.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage

/**
 * Shared image composable backed by Coil.
 *
 * Standard HTTPS URLs (including Supabase Storage public URLs) load and cache normally.
 * Legacy `data:image/...;base64,...` strings already stored in Firestore are handled
 * asynchronously off the main thread by [com.renteasy.app.data.image.Base64Fetcher],
 * registered on the global Coil [coil.ImageLoader] in [com.renteasy.app.RentEasyApp].
 */
@Composable
fun RentEasyImage(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    AsyncImage(
        model = model?.takeIf { it.isNotBlank() } ?: FALLBACK_IMAGE_URL,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier
    )
}

private const val FALLBACK_IMAGE_URL =
    "https://images.unsplash.com/photo-1560518883-ce09059eeffa?auto=format&fit=crop&q=80&w=800"

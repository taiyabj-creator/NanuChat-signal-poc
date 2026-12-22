package com.nanu.chat.signalpoc.ui.component

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanu.chat.signalpoc.data.AvatarStore

/**
 * A user's profile picture, falling back to the initials disc when they have
 * not set one (or while it is still downloading).
 *
 * The cached image is read synchronously so the first frame is already correct;
 * the network refresh runs in the background and recomposes only on a change.
 */
@Composable
fun UserAvatar(
    name: String,
    userId: Long,
    store: AvatarStore,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val version by store.version.collectAsStateWithLifecycle()
    var bytes by remember(userId) { mutableStateOf(store.cached(userId)) }

    LaunchedEffect(userId, version) {
        bytes = store.load(userId, force = version > 0L) ?: store.cached(userId)
    }

    val bitmap = remember(bytes) {
        bytes?.let { data ->
            runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = name,
            modifier = modifier
                .size(size)
                .clip(CircleShape),
            contentScale = ContentScale.Crop
        )
    } else {
        Avatar(name = name, size = size, modifier = modifier)
    }
}

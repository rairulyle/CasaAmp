package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.skullpluggery.casaamp.core.image.serverImageUrl
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.theme.rememberImageRetry

fun initialOf(name: String): String = name.trim().ifEmpty { null }?.let { String(Character.toChars(Character.toUpperCase(it.codePointAt(0)))) }.orEmpty()

/** The account's picture, or its initial while there is none; fills the circle it is put in. */
@Composable
fun Avatar(account: Account, initialStyle: TextStyle) {
    val url = serverImageUrl(account.baseUrl, account.avatarUrl)
    var loaded by remember(url) { mutableStateOf(false) }
    val retry = rememberImageRetry(url)
    Box(modifier = Modifier.fillMaxSize().clip(CircleShape), contentAlignment = Alignment.Center) {
        if (!loaded) Text(text = initialOf(account.name), style = initialStyle)
        if (url != null) key(retry.askedOn) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = {
                    loaded = it is AsyncImagePainter.State.Success
                    retry.failed = it is AsyncImagePainter.State.Error
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

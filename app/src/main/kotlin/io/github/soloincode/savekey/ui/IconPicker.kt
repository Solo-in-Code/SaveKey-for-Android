// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CustomIcon
import io.github.soloincode.savekey.core.Database
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Chooses an icon, as on iPhone: the database's custom icons, a new one from Photos (scaled to
 * 128 px), and the 69 standard KeePass icons. [onPick] gets the standard id and the custom icon (or null).
 */
@Composable
fun IconPickerDialog(
    db: Database,
    iconID: Int,
    customIconUUID: UUID?,
    onDismiss: () -> Unit,
    onPick: (Int, UUID?) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        IconPickerContent(db, iconID, customIconUUID, onDismiss, onPick)
    }
}

@Composable
private fun IconPickerContent(db: Database, iconID: Int, customIconUUID: UUID?, onDismiss: () -> Unit, onPick: (Int, UUID?) -> Unit) {
    val context = LocalContext.current
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    val customIcons = db.meta.customIcons.toList()
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val png = withContext(Dispatchers.IO) { iconPng(context, uri) }
            if (png == null) {
                problem = context.getString(R.string.image_unreadable)
            } else {
                // Added to the database at once (as on iPhone); saved with the entry or group.
                val icon = CustomIcon(data = png)
                db.meta.customIcons.add(icon)
                onPick(iconID, icon.uuid)
            }
        }
    }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(R.string.icon),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel), onDismiss) },
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 60.dp),
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (customIcons.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { GridHeader(stringResource(R.string.custom_icons)) }
                items(customIcons, key = { "c" + it.uuid }) { icon ->
                    IconCell(selected = customIconUUID == icon.uuid, onClick = { onPick(iconID, icon.uuid) }) {
                        KeePassIcon(0, icon, size = 48.dp)
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ms_image), contentDescription = null, tint = c.accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.add_icon_from_photos), fontSize = 17.sp, color = c.accent)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { GridHeader(stringResource(R.string.standard_icons)) }
            items((0 until KeePassIcons.count).toList(), key = { "s$it" }) { id ->
                IconCell(selected = customIconUUID == null && iconID == id, onClick = { onPick(id, null) }) {
                    KeePassIcon(id, null, size = 48.dp)
                }
            }
        }
    }
    problem?.let { message ->
        ConfirmDialog(stringResource(R.string.icon), message, stringResource(R.string.ok), onDismiss = { problem = null }) { problem = null }
    }
}

@Composable
private fun GridHeader(text: String) {
    Text(
        text,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        color = SK.colors.text,
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun IconCell(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val c = SK.colors
    Box(Modifier.padding(6.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .clip(RoundedCornerShape(13.dp))
                .border(3.dp, if (selected) c.accent else Color.Transparent, RoundedCornerShape(13.dp))
                .clickable(onClick = onClick)
                .padding(3.dp),
        ) { content() }
    }
}

/** The picked image as a PNG at most 128 px on its longest side, or null if it can't be read. */
private fun iconPng(context: Context, uri: Uri): ByteArray? = try {
    // Read the size first, then decode at a fraction of it: a phone photo is far bigger than an icon.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 256) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    bitmap?.let {
        val scale = minOf(1f, 128f / max(it.width, it.height))
        val scaled = Bitmap.createScaledBitmap(it, max(1, (it.width * scale).roundToInt()), max(1, (it.height * scale).roundToInt()), true)
        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

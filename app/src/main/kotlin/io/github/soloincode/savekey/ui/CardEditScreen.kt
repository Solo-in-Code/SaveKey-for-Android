// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.Attachment
import io.github.soloincode.savekey.core.CardBrand
import io.github.soloincode.savekey.core.CardExpiry
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.core.SpecialFolder
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.TemporaryFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.Year
import java.util.UUID

/**
 * "New card" / "Edit card", as on iPhone: a live picture of the card, its details, notes, and
 * photos of the front and back. A new card goes in [groupUuid], or the Banking folder when null.
 */
@Composable
fun CardEditScreen(uuid: UUID?, groupUuid: UUID?) {
    val context = LocalContext.current
    val c = SK.colors
    val scope = rememberCoroutineScope()
    val db = Session.database ?: return
    val entry = uuid?.let { db.entry(it) }
    if ((uuid != null && entry == null) || !Session.isWritable) {
        LaunchedEffect(uuid) { Session.pop() }
        return
    }
    val bankingName = stringResource(R.string.group_banking)
    val cardWord = stringResource(R.string.card_word)
    val base = remember(uuid) { entry?.let { PaymentCard.from(it) } ?: PaymentCard() }
    val baseImages = remember(uuid) { entry?.let { cardImages(it) }.orEmpty() }

    var title by rememberSaveable { mutableStateOf(entry?.title ?: "") }
    var holder by rememberSaveable { mutableStateOf(base.holder) }
    var numberText by rememberSaveable { mutableStateOf(base.formattedNumber) }
    var brandChoice by rememberSaveable {
        mutableStateOf(if (base.brand.isEmpty() || base.brand == base.detectedBrand?.displayName) "" else base.brand)
    }
    var expMonth by rememberSaveable { mutableIntStateOf(base.expiry?.month ?: 0) }
    var expYear by rememberSaveable { mutableIntStateOf(base.expiry?.year ?: 0) }
    var cvv by rememberSaveable { mutableStateOf(base.cvv) }
    var pin by rememberSaveable { mutableStateOf(base.pin) }
    var notes by rememberSaveable { mutableStateOf(entry?.notes ?: "") }
    var showCvv by remember { mutableStateOf(false) }
    val reveal = remember { mutableStateOf(entry == null) }
    var front by remember { mutableStateOf(baseImages.firstOrNull { it.name == PaymentCard.FRONT_IMAGE_NAME }?.data) }
    var back by remember { mutableStateOf(baseImages.firstOrNull { it.name == PaymentCard.BACK_IMAGE_NAME }?.data) }
    var imagesChanged by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    val digits = PaymentCard.digits(numberText)
    val draft = base.copy(
        holder = holder.trim(),
        number = digits,
        brand = brandChoice,
        expiry = if (expMonth > 0 && expYear > 0) CardExpiry.of(expMonth, expYear) else null,
        cvv = cvv,
        pin = pin,
    ).withFieldsOf(base)
    val original = remember(uuid) { Triple(entry?.title ?: "", entry?.notes ?: "", base) }
    val changed = imagesChanged || title != original.first || notes != original.second || draft != original.third

    fun close() = Session.pop()

    fun save() {
        val trimmed = title.trim()
        val finalTitle = trimmed.ifEmpty { draft.defaultTitle(cardWord) }
        fun write(target: io.github.soloincode.savekey.core.KPEntry) {
            draft.apply(target)
            target.title = finalTitle
            target.notes = notes
            if (imagesChanged) {
                target.attachments.removeAll { it.name in PaymentCard.IMAGE_NAMES }
                front?.let { target.attachments.add(Attachment(PaymentCard.FRONT_IMAGE_NAME, it)) }
                back?.let { target.attachments.add(Attachment(PaymentCard.BACK_IMAGE_NAME, it)) }
            }
        }
        if (entry == null) {
            val group = groupUuid?.let { db.group(it) } ?: SpecialFolder.BANKING.findOrCreate(db, bankingName)
            val created = db.createEntry(group)
            created.iconID = SpecialFolder.BANKING.iconID
            created.userName = ""
            write(created)
            created.times.touch(modified = true)
        } else {
            if (!changed) return close()
            entry.backupToHistory(db.meta.historyMaxItems, db.meta.historyMaxSize)
            write(entry)
            entry.times.touch(modified = true)
        }
        Session.commit(context)
        close()
    }

    BackHandler { if (changed) confirmDiscard = true else close() }

    Scaffold(
        containerColor = c.background,
        topBar = {
            InlineTitleBar(
                stringResource(if (entry == null) R.string.new_card else R.string.edit_card),
                navigation = { GlassButton(R.drawable.ms_close, stringResource(R.string.cancel)) { if (changed) confirmDiscard = true else close() } },
                actions = {
                    if (digits.isNotEmpty() || title.isNotBlank()) GlassButton(R.drawable.ms_check, stringResource(R.string.save)) { save() }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            KeyboardNotice()
            CardPreview(draft, title, reveal)

            SectionHeader(stringResource(R.string.card_details))
            val rows = 7
            GroupedRow(0, rows) {
                FormField(title, { title = it }, stringResource(R.string.card_name_placeholder), capitalization = KeyboardCapitalization.Sentences)
            }
            GroupedRow(1, rows) {
                FormField(holder, { holder = it }, stringResource(R.string.card_holder), capitalization = KeyboardCapitalization.Characters)
            }
            GroupedRow(2, rows) {
                FormField(
                    numberText,
                    { numberText = PaymentCard.format(it, CardBrand.named(brandChoice)) },
                    stringResource(R.string.card_number),
                    monospace = true,
                    keyboard = KeyboardType.Number,
                )
                if (digits.isNotEmpty()) {
                    Icon(
                        painterResource(if (draft.isNumberValid) R.drawable.ms_check_circle else R.drawable.ms_warning),
                        contentDescription = null,
                        tint = if (draft.isNumberValid) c.green else c.orange,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            val detected = CardBrand.detect(digits)
            val brandOptions = buildList {
                add("" to if (detected != null) stringResource(R.string.automatic_brand, detected.displayName) else stringResource(R.string.appearance_automatic))
                CardBrand.entries.forEach { add(it.displayName to it.displayName) }
                if (brandChoice.isNotEmpty() && CardBrand.named(brandChoice) == null) add(brandChoice to brandChoice)
            }
            PickerRow(stringResource(R.string.card_brand), 3, rows, brandOptions, brandChoice) {
                brandChoice = it
                numberText = PaymentCard.format(numberText, CardBrand.named(it))
            }
            GroupedRow(4, rows) {
                Text(stringResource(R.string.valid_thru), fontSize = 17.sp, color = c.text, modifier = Modifier.weight(1f))
                NumberMenu(if (expMonth == 0) stringResource(R.string.mm) else "%02d".format(expMonth), listOf(0) + (1..12).toList(), { if (it == 0) context.getString(R.string.mm) else "%02d".format(it) }) { expMonth = it }
                Text("/", fontSize = 17.sp, color = c.secondaryText)
                val now = Year.now().value
                val years = ((now - 10)..(now + 20)).toMutableList().apply { if (expYear > 0 && expYear !in this) { add(expYear); sort() } }
                NumberMenu(if (expYear == 0) stringResource(R.string.yyyy) else expYear.toString(), listOf(0) + years, { if (it == 0) context.getString(R.string.yyyy) else it.toString() }) { expYear = it }
            }
            GroupedRow(5, rows) {
                FormField(cvv, { cvv = PaymentCard.digits(it).take(4) }, stringResource(R.string.security_code_cvv), hidden = !showCvv, monospace = true, keyboard = KeyboardType.NumberPassword)
                IconButton(onClick = { showCvv = !showCvv }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painterResource(if (showCvv) R.drawable.ms_visibility_off_outline else R.drawable.ms_visibility_outline),
                        contentDescription = stringResource(if (showCvv) R.string.hide else R.string.show),
                        tint = c.accent,
                    )
                }
            }
            GroupedRow(6, rows) {
                FormField(pin, { pin = PaymentCard.digits(it).take(12) }, stringResource(R.string.pin_optional), hidden = true, monospace = true, keyboard = KeyboardType.NumberPassword)
            }
            if (digits.isNotEmpty() && !draft.isNumberValid) {
                Text(stringResource(R.string.card_checksum_long), fontSize = 15.sp, color = c.orange, modifier = Modifier.padding(start = 34.dp, end = 34.dp, top = 8.dp))
            }

            SectionHeader(stringResource(R.string.card_images))
            GroupedRow(0, 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    CardImageSlot(front, stringResource(R.string.card_front), onPicked = { front = it; imagesChanged = true; reveal.value = true }, onError = { problem = it }) {
                        front = null
                        imagesChanged = true
                    }
                    CardImageSlot(back, stringResource(R.string.card_back), onPicked = { back = it; imagesChanged = true }, onError = { problem = it }) {
                        back = null
                        imagesChanged = true
                    }
                }
            }
            SectionFooter(stringResource(R.string.card_images_footer))

            SectionHeader(stringResource(R.string.notes))
            GroupedRow(0, 1) {
                FormField(notes, { notes = it }, stringResource(R.string.notes), singleLine = false, capitalization = KeyboardCapitalization.Sentences, minHeight = 80.dp)
            }

            if (entry == null) {
                val folder = groupUuid?.let { db.group(it)?.name } ?: SpecialFolder.BANKING.find(db, bankingName)?.name ?: bankingName
                Spacer(Modifier.height(26.dp))
                GroupedRow(0, 1) {
                    Icon(painterResource(R.drawable.ms_folder_outline), contentDescription = null, tint = c.secondaryText, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.saved_in, folder), fontSize = 15.sp, color = c.secondaryText)
                }
            }
            problem?.let { SectionError(it) }
            Spacer(Modifier.height(40.dp))
        }
    }

    if (confirmDiscard) {
        ConfirmDialog(
            stringResource(R.string.discard_changes_title),
            null,
            stringResource(R.string.discard_changes),
            dismissLabel = stringResource(R.string.keep_editing),
            onDismiss = { confirmDiscard = false },
        ) {
            confirmDiscard = false
            close()
        }
    }
}

/** A value with a drop-down of choices (month or year of "Valid thru"). */
@Composable
private fun NumberMenu(label: String, options: List<Int>, text: (Int) -> String, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text(label, fontSize = 17.sp, color = SK.colors.accent) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (o in options) {
                DropdownMenuItem(text = { Text(text(o)) }, onClick = {
                    open = false
                    onPick(o)
                })
            }
        }
    }
}

/** One side of the card: its photo, or a placeholder; tap to take or choose a photo, or remove it. */
@Composable
private fun CardImageSlot(data: ByteArray?, label: String, onPicked: (ByteArray) -> Unit, onError: (String) -> Unit, onRemove: () -> Unit) {
    val context = LocalContext.current
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val unreadable = stringResource(R.string.image_unreadable)

    fun load(uri: Uri) {
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) { runCatching { cardJpeg(context, uri) }.getOrNull() }
            if (jpeg == null) onError(unreadable) else onPicked(jpeg)
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) load(uri)
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) load(uri) }

    Box {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { menu = true }) {
            val bitmap = remember(data) { data?.let { decodeImage(it, 400) } }
            if (bitmap != null) {
                Image(bitmap, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.height(64.dp).clip(RoundedCornerShape(6.dp)))
            } else {
                Box(
                    Modifier.size(96.dp, 64.dp).clip(RoundedCornerShape(6.dp)).background(c.secondaryText.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ms_photo_camera), contentDescription = null, tint = c.accent, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(label, fontSize = 12.sp, color = c.secondaryText)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.take_photo)) },
                leadingIcon = { Icon(painterResource(R.drawable.ms_photo_camera), contentDescription = null) },
                onClick = {
                    menu = false
                    val uri = TemporaryFiles.write(context, "camera-" + UUID.randomUUID() + ".jpg", ByteArray(0))
                    cameraUri = uri
                    camera.launch(uri)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.choose_photo)) },
                leadingIcon = { Icon(painterResource(R.drawable.ms_photo_library), contentDescription = null) },
                onClick = {
                    menu = false
                    photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
            )
            if (data != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove), color = c.red) },
                    leadingIcon = { Icon(painterResource(R.drawable.ms_delete), contentDescription = null, tint = c.red) },
                    onClick = {
                        menu = false
                        onRemove()
                    },
                )
            }
        }
    }
}

/** A photo of a card as a JPEG at most 1400 px on its longest side, turned upright (as on iPhone). */
private fun cardJpeg(context: Context, uri: Uri): ByteArray? {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1400) sample *= 2
    var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest > 1400) {
        val scale = 1400f / longest
        bitmap = Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
    }
    val rotation = when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (rotation != 0f) {
        bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation) }, true)
    }
    return ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
        out.toByteArray()
    }
}

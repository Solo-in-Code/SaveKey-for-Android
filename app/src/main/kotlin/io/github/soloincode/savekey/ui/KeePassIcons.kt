// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.core.CustomIcon

/**
 * The 69 standard KeePass icons, in the same order and with the same meaning as the iPhone app's
 * collection (Shared/Icons.swift). The iPhone uses Apple's SF Symbols, which Apple licenses only
 * for Apple platforms, so Android uses the closest Material Symbols (Apache License 2.0).
 */
object KeePassIcons {
    private val icons: IntArray = intArrayOf(
        R.drawable.ms_key_vertical, // 0 Key — key.fill
        R.drawable.ms_language, // 1 World — globe
        R.drawable.ms_warning, // 2 Warning — exclamationmark.triangle.fill
        R.drawable.ms_dns, // 3 Network server — server.rack
        R.drawable.ms_push_pin, // 4 Marked directory — pin.fill
        R.drawable.ms_forum, // 5 User communication — bubble.left.and.bubble.right.fill
        R.drawable.ms_extension, // 6 Parts — puzzlepiece.fill
        R.drawable.ms_sticky_note_2, // 7 Notepad — note.text
        R.drawable.ms_lan, // 8 World socket — network
        R.drawable.ms_badge, // 9 Identity — person.text.rectangle.fill
        R.drawable.ms_description, // 10 Paper ready — doc.text.fill
        R.drawable.ms_photo_camera, // 11 Digicam — camera.fill
        R.drawable.ms_sensors, // 12 IR communication — antenna.radiowaves.left.and.right
        R.drawable.ms_key, // 13 Multi keys — key.horizontal.fill
        R.drawable.ms_bolt, // 14 Energy — bolt.fill
        R.drawable.ms_scanner, // 15 Scanner — scanner.fill
        R.drawable.ms_stars, // 16 World star — star.circle.fill
        R.drawable.ms_album, // 17 CD-ROM — opticaldisc
        R.drawable.ms_desktop_windows, // 18 Monitor — display
        R.drawable.ms_mail, // 19 E-mail — envelope.fill
        R.drawable.ms_settings, // 20 Configuration — gearshape.fill
        R.drawable.ms_content_paste, // 21 Clipboard ready — doc.on.clipboard.fill
        R.drawable.ms_note_add, // 22 Paper new — doc.badge.plus
        R.drawable.ms_web_asset, // 23 Screen — macwindow
        R.drawable.ms_offline_bolt, // 24 Energy careful — bolt.trianglebadge.exclamationmark.fill
        R.drawable.ms_inbox, // 25 E-mail box — tray.full.fill
        R.drawable.ms_hard_drive, // 26 Disk — internaldrive.fill
        R.drawable.ms_storage, // 27 Drive — externaldrive.fill
        R.drawable.ms_find_in_page, // 28 Paper Q — doc.text.magnifyingglass
        R.drawable.ms_terminal, // 29 Terminal encrypted — terminal.fill
        R.drawable.ms_code, // 30 Console — chevron.left.forwardslash.chevron.right
        R.drawable.ms_print, // 31 Printer — printer.fill
        R.drawable.ms_apps, // 32 Program icons — square.grid.3x3.fill
        R.drawable.ms_smart_display, // 33 Run — play.rectangle.fill
        R.drawable.ms_build, // 34 Settings — wrench.and.screwdriver.fill
        R.drawable.ms_computer, // 35 World computer — desktopcomputer
        R.drawable.ms_archive, // 36 Archive — archivebox.fill
        R.drawable.ms_credit_card, // 37 Home banking — creditcard.fill
        R.drawable.ms_usb, // 38 Drive Windows — externaldrive.connected.to.line.below.fill
        R.drawable.ms_schedule, // 39 Clock — clock.fill
        R.drawable.ms_drafts, // 40 E-mail search — envelope.open.fill
        R.drawable.ms_flag, // 41 Paper flag — flag.fill
        R.drawable.ms_memory, // 42 Memory — memorychip.fill
        R.drawable.ms_delete, // 43 Recycle bin — trash.fill
        R.drawable.ms_article, // 44 Note — note
        R.drawable.ms_cancel, // 45 Expired — xmark.circle.fill
        R.drawable.ms_info, // 46 Info — info.circle.fill
        R.drawable.ms_package_2, // 47 Package — shippingbox.fill
        R.drawable.ms_folder, // 48 Folder — folder.fill
        R.drawable.ms_folder_open, // 49 Folder open — folder
        R.drawable.ms_inventory_2, // 50 Folder package — archivebox
        R.drawable.ms_lock_open, // 51 Lock open — lock.open.fill
        R.drawable.ms_lock, // 52 Paper locked — lock.doc.fill
        R.drawable.ms_check_circle, // 53 Checked — checkmark.circle.fill
        R.drawable.ms_edit, // 54 Pen — pencil
        R.drawable.ms_image, // 55 Thumbnail — photo.fill
        R.drawable.ms_menu_book, // 56 Book — book.fill
        R.drawable.ms_format_list_bulleted, // 57 List — list.bullet
        R.drawable.ms_passkey, // 58 User key — person.badge.key.fill
        R.drawable.ms_handyman, // 59 Tool — hammer.fill
        R.drawable.ms_home, // 60 Home — house.fill
        R.drawable.ms_star, // 61 Star — star.fill
        R.drawable.ms_pets, // 62 Tux — pawprint.fill
        R.drawable.ms_eco, // 63 Feather — leaf.fill
        R.drawable.ms_phone_iphone, // 64 Apple — applelogo (Apple's logo can't be used; a phone instead)
        R.drawable.ms_public, // 65 Wiki — w.circle.fill
        R.drawable.ms_monetization_on, // 66 Money — dollarsign.circle.fill
        R.drawable.ms_verified, // 67 Certificate — checkmark.seal.fill
        R.drawable.ms_smartphone, // 68 BlackBerry — candybarphone
    )

    /** How many standard icons there are (ids 0 until count). */
    val count: Int get() = icons.size

    @DrawableRes
    fun forId(id: Int): Int = if (id in icons.indices) icons[id] else R.drawable.ms_key_vertical
}

/**
 * An entry or group icon on a rounded tile, like `KeePassIconView` on iPhone: an orange symbol on
 * slate in light mode, slate on orange in dark mode. Custom icons keep a neutral backdrop.
 */
@Composable
fun KeePassIcon(iconId: Int, customIcon: CustomIcon?, size: Dp = 36.dp, dimmed: Boolean = false) {
    val c = SK.colors
    val image: ImageBitmap? = remember(customIcon) {
        customIcon?.let { icon ->
            try {
                BitmapFactory.decodeByteArray(icon.data, 0, icon.data.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }
    val shape = RoundedCornerShape(size * 0.26f)
    Box(
        Modifier
            .size(size)
            .alpha(if (dimmed) 0.45f else 1f)
            .background(if (image != null) c.text.copy(alpha = 0.06f) else c.iconTile, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, contentDescription = null, modifier = Modifier.size(size * 0.78f))
        } else {
            Icon(painterResource(KeePassIcons.forId(iconId)), contentDescription = null, tint = c.iconSymbol, modifier = Modifier.size(size * 0.6f))
        }
    }
}

/** A tile with any symbol (database list, unlock header). */
@Composable
fun SymbolTile(@DrawableRes icon: Int, size: Dp, tile: Color, symbol: Color, corner: Dp) {
    Box(Modifier.size(size).background(tile, RoundedCornerShape(corner)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, tint = symbol, modifier = Modifier.size(size * 0.58f))
    }
}

// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CardMembership
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DesktopMac
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoveToInbox
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Scanner
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.CustomIcon

/** The 69 standard KeePass icons, matched to Material icons as the iPhone app matches them to SF Symbols. */
object KeePassIcons {
    private val icons: List<ImageVector> = listOf(
        Icons.Filled.VpnKey, // 0 Key
        Icons.Filled.Public, // 1 World
        Icons.Filled.Warning, // 2 Warning
        Icons.Filled.Dns, // 3 Network server
        Icons.Filled.Bookmark, // 4 Marked directory
        Icons.Filled.Forum, // 5 User communication
        Icons.Filled.Extension, // 6 Parts
        Icons.AutoMirrored.Filled.ListAlt, // 7 Notepad
        Icons.Filled.SettingsEthernet, // 8 World socket
        Icons.Filled.AccountBox, // 9 Identity
        Icons.Filled.Description, // 10 Paper ready
        Icons.Filled.PhotoCamera, // 11 Digicam
        Icons.Filled.SettingsInputAntenna, // 12 IR communication
        Icons.Filled.VpnKey, // 13 Multi keys
        Icons.Filled.FlashOn, // 14 Energy
        Icons.Filled.Scanner, // 15 Scanner
        Icons.Filled.Stars, // 16 World star
        Icons.Filled.Album, // 17 CD-ROM
        Icons.Filled.DesktopWindows, // 18 Monitor
        Icons.Filled.Email, // 19 E-mail
        Icons.Filled.Settings, // 20 Configuration
        Icons.Filled.ContentPaste, // 21 Clipboard ready
        Icons.AutoMirrored.Filled.NoteAdd, // 22 Paper new
        Icons.Filled.DesktopMac, // 23 Screen
        Icons.Filled.OfflineBolt, // 24 Energy careful
        Icons.Filled.Inbox, // 25 E-mail box
        Icons.Filled.Save, // 26 Disk
        Icons.Filled.Storage, // 27 Drive
        Icons.Filled.FindInPage, // 28 Paper Q
        Icons.Filled.EnhancedEncryption, // 29 Terminal encrypted
        Icons.Filled.Code, // 30 Console
        Icons.Filled.Print, // 31 Printer
        Icons.Filled.Apps, // 32 Program icons
        Icons.Filled.PlayCircleFilled, // 33 Run
        Icons.Filled.Build, // 34 Settings
        Icons.Filled.Computer, // 35 World computer
        Icons.Filled.Archive, // 36 Archive
        Icons.Filled.CreditCard, // 37 Home banking / credit card
        Icons.Filled.Usb, // 38 Drive Windows
        Icons.Filled.Schedule, // 39 Clock
        Icons.Filled.Drafts, // 40 E-mail search
        Icons.Filled.Flag, // 41 Paper flag
        Icons.Filled.Memory, // 42 Memory
        Icons.Filled.Delete, // 43 Recycle bin
        Icons.AutoMirrored.Filled.InsertDriveFile, // 44 Note
        Icons.Filled.Cancel, // 45 Expired
        Icons.Filled.Info, // 46 Info
        Icons.Filled.MoveToInbox, // 47 Package
        Icons.Filled.Folder, // 48 Folder
        Icons.Filled.FolderOpen, // 49 Folder open
        Icons.Filled.Unarchive, // 50 Folder package
        Icons.Filled.LockOpen, // 51 Lock open
        Icons.Filled.Lock, // 52 Paper locked
        Icons.Filled.CheckCircle, // 53 Checked
        Icons.Filled.Edit, // 54 Pen
        Icons.Filled.Image, // 55 Thumbnail
        Icons.Filled.Book, // 56 Book
        Icons.AutoMirrored.Filled.List, // 57 List
        Icons.Filled.VerifiedUser, // 58 User key
        Icons.Filled.SettingsApplications, // 59 Tool
        Icons.Filled.Home, // 60 Home
        Icons.Filled.Star, // 61 Star
        Icons.Filled.Pets, // 62 Tux
        Icons.Filled.Spa, // 63 Feather
        Icons.Filled.PhoneIphone, // 64 Apple
        Icons.Filled.Language, // 65 Wiki
        Icons.Filled.AttachMoney, // 66 Money
        Icons.Filled.CardMembership, // 67 Certificate
        Icons.Filled.Smartphone, // 68 BlackBerry
    )

    fun forId(id: Int): ImageVector = icons.getOrElse(id) { Icons.Filled.VpnKey }
}

/**
 * An entry or group icon on a rounded tile, like `KeePassIconView` on iPhone: an orange symbol on
 * slate in light mode, slate on orange in dark mode. Custom icons keep a neutral backdrop.
 */
@Composable
fun KeePassIcon(iconId: Int, customIcon: CustomIcon?, size: Dp = 34.dp, dimmed: Boolean = false) {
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
            Icon(KeePassIcons.forId(iconId), contentDescription = null, tint = c.iconSymbol, modifier = Modifier.size(size * 0.56f))
        }
    }
}

/** A tile with any symbol (database list, unlock header). */
@Composable
fun SymbolTile(
    painter: androidx.compose.ui.graphics.painter.Painter,
    size: Dp,
    tile: androidx.compose.ui.graphics.Color,
    symbol: androidx.compose.ui.graphics.Color,
    corner: Dp,
) {
    Box(Modifier.size(size).background(tile, RoundedCornerShape(corner)), contentAlignment = Alignment.Center) {
        Icon(painter, contentDescription = null, tint = symbol, modifier = Modifier.size(size * 0.55f))
    }
}

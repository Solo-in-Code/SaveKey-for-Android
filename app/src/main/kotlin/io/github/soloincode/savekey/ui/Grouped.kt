// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.R
import io.github.soloincode.savekey.data.Session
import io.github.soloincode.savekey.data.Toasts
import kotlinx.coroutines.delay

// Building blocks that reproduce the iPhone app's inset grouped lists and navigation bars.

private val Corner = 10.dp
private val SideMargin = 16.dp

@Composable
fun BackButton() {
    val context = LocalContext.current
    IconButton(onClick = { Session.back(context) }) {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = stringResource(R.string.back),
            modifier = Modifier.size(34.dp),
        )
    }
}

/** A navigation bar with a large bold title that shrinks on scroll (list screens). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LargeTitleBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    showBack: Boolean,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = SK.colors
    LargeTopAppBar(
        title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { if (showBack) BackButton() },
        actions = actions,
        colors = TopAppBarDefaults.largeTopAppBarColors(
            containerColor = c.background,
            scrolledContainerColor = c.background,
            navigationIconContentColor = c.accent,
            titleContentColor = c.text,
            actionIconContentColor = c.accent,
        ),
        scrollBehavior = scrollBehavior,
    )
}

/** A navigation bar with a small centred title (unlock and entry screens). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InlineTitleBar(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    val c = SK.colors
    CenterAlignedTopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { BackButton() },
        actions = actions,
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = c.background,
            scrolledContainerColor = c.background,
            navigationIconContentColor = c.accent,
            titleContentColor = c.text,
            actionIconContentColor = c.accent,
        ),
    )
}

/** Small grey upper-case title above a section. */
@Composable
fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        fontSize = 13.sp,
        color = SK.colors.secondaryText,
        modifier = Modifier.padding(start = SideMargin + 16.dp, end = SideMargin + 16.dp, top = 24.dp, bottom = 7.dp),
    )
}

/** Small grey note under a section. */
@Composable
fun SectionFooter(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = SK.colors.secondaryText,
        modifier = Modifier.padding(start = SideMargin + 16.dp, end = SideMargin + 16.dp, top = 7.dp),
    )
}

/**
 * One row of a rounded section. [index] and [count] give the rounded corners at the top and
 * bottom of the section, and the thin separator between rows (starting at [dividerStart]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupedRow(
    index: Int,
    count: Int,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    dividerStart: Dp = 16.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val c = SK.colors
    val top = if (index == 0) Corner else 0.dp
    val bottom = if (index == count - 1) Corner else 0.dp
    var m = Modifier
        .padding(horizontal = SideMargin)
        .fillMaxWidth()
        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
        .background(c.row)
    if (onClick != null || onLongClick != null) {
        m = m.combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)
    }
    Column(m) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (index < count - 1) {
            HorizontalDivider(Modifier.padding(start = dividerStart), thickness = 0.5.dp, color = c.separator)
        }
    }
}

/** The grey ">" at the end of a row that opens another screen. */
@Composable
fun Chevron() {
    Icon(
        Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = SK.colors.tertiaryText,
        modifier = Modifier.size(22.dp),
    )
}

/** "Password copied · clears in 1 min", in a capsule at the bottom of the screen. */
@Composable
fun ToastHost() {
    val message = Toasts.message ?: return
    val serial = Toasts.serial
    LaunchedEffect(serial) {
        delay(1800)
        Toasts.dismiss(serial)
    }
    val c = SK.colors
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 24.dp), contentAlignment = Alignment.BottomCenter) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (c.isDark) SaveKeyColors.SlateRow else androidx.compose.ui.graphics.Color(0xFFF7F7F9),
            contentColor = c.text,
            shadowElevation = 6.dp,
        ) {
            Text(
                message,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

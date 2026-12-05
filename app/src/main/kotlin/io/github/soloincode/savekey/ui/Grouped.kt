// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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

// Building blocks that reproduce the iPhone app's (iOS 26) navigation bars and inset grouped lists.

private val Corner = 26.dp
private val SideMargin = 16.dp

/** A round "glass" button in the navigation bar, like the iPhone's back and lock buttons. */
@Composable
fun GlassButton(@DrawableRes icon: Int, contentDescription: String, onClick: () -> Unit) {
    val c = SK.colors
    Box(
        Modifier
            .padding(horizontal = 8.dp)
            .size(44.dp)
            .shadow(if (c.isDark) 0.dp else 3.dp, CircleShape)
            .clip(CircleShape)
            .background(c.glass)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = contentDescription, tint = c.text, modifier = Modifier.size(26.dp))
    }
}

@Composable
fun BackButton() {
    val context = LocalContext.current
    GlassButton(R.drawable.ms_chevron_left, stringResource(R.string.back)) { Session.back(context) }
}

/** A navigation bar with a large bold title under the buttons that shrinks on scroll (list screens). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LargeTitleBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    navigation: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = SK.colors
    LargeTopAppBar(
        title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = navigation,
        actions = actions,
        colors = TopAppBarDefaults.largeTopAppBarColors(
            containerColor = c.background,
            scrolledContainerColor = c.background,
            navigationIconContentColor = c.text,
            titleContentColor = c.text,
            actionIconContentColor = c.text,
        ),
        scrollBehavior = scrollBehavior,
    )
}

/** A navigation bar with a back button and a small title next to it (unlock and entry screens). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InlineTitleBar(
    title: String,
    navigation: @Composable () -> Unit = { BackButton() },
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = SK.colors
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = navigation,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = c.background,
            scrolledContainerColor = c.background,
            navigationIconContentColor = c.text,
            titleContentColor = c.text,
            actionIconContentColor = c.text,
        ),
    )
}

/** Bold title above a section ("Groups", "Details"), as on iOS 26. */
@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        color = SK.colors.text.copy(alpha = 0.85f),
        modifier = Modifier.padding(start = SideMargin + 18.dp, end = SideMargin + 18.dp, top = 26.dp, bottom = 8.dp),
    )
}

/** Small grey note under a section. */
@Composable
fun SectionFooter(text: String) {
    Text(
        text,
        fontSize = 15.sp,
        color = SK.colors.secondaryText,
        modifier = Modifier.padding(start = SideMargin + 18.dp, end = SideMargin + 18.dp, top = 8.dp),
    )
}

/** A red message under a section, in place of its footer. */
@Composable
fun SectionError(text: String) {
    Text(
        text,
        fontSize = 15.sp,
        color = SK.colors.red,
        modifier = Modifier.padding(start = SideMargin + 18.dp, end = SideMargin + 18.dp, top = 8.dp),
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
    dividerStart: Dp = 18.dp,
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
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = 18.dp, end = 14.dp, top = if (index == 0) 12.dp else 10.dp, bottom = if (index == count - 1) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (index < count - 1) {
            HorizontalDivider(Modifier.padding(start = dividerStart, end = 18.dp), thickness = 0.5.dp, color = c.separator)
        }
    }
}

/** The grey ">" at the end of a row that opens another screen. */
@Composable
fun Chevron() {
    Icon(
        painterResource(R.drawable.ms_chevron_right),
        contentDescription = null,
        tint = SK.colors.tertiaryText,
        modifier = Modifier.size(24.dp),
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
            color = c.glass,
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

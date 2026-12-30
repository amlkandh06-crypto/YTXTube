package com.rawatube.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import kotlin.math.roundToInt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin







class LobedShape(private val lobes: Int, private val depth: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val steps = 120
        for (i in 0..steps) {
            val t = (i.toFloat() / steps) * 2f * PI.toFloat()
            val r = 1f - depth + depth * cos(lobes * t)
            val x = cx + cx * r * cos(t)
            val y = cy + cy * r * sin(t)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

val CookieShape = LobedShape(lobes = 9, depth = 0.075f)
val SunnyShape = LobedShape(lobes = 8, depth = 0.05f)



private val ScreenHeaderHorizontal = 16.dp


@Composable
fun ScreenHeader(
    title: String,
    brandMark: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = ScreenHeaderHorizontal, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (brandMark) {
            BrandMark()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            fontFamily = RoundedHeavy,
            fontWeight = FontWeight.Bold,
            fontSize = TextSize.ScreenTitle,
            letterSpacing = if (LanguageSettings.isArabic) 0.sp else (-0.5).sp,
            maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}


@Composable
fun BackScreenHeader(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = ScreenHeaderHorizontal, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(10.dp))
        content()
    }
}

@Composable
fun BrandMark() {
    // The asset is a white silhouette, so it has to be tinted to the current content colour:
    // untinted it was white on the light theme's near-white surface and disappeared.
    Image(
        painter = painterResource(R.drawable.ic_brand_r),
        contentDescription = null,
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
            androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier.size(26.dp),
    )
}

@Composable
fun CircleAction(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(38.dp).minimumInteractiveComponentSize()
            .pressable(onClick = onClick)
            .clip(CircleShape)
            .background(c.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = c.onSurface, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
        fontFamily = RoundedHeavy,
        fontWeight = FontWeight.ExtraBold,
        fontSize = TextSize.ScreenTitle,
        letterSpacing = if (LanguageSettings.isArabic) 0.sp else (-0.6).sp,
    )
}








@Composable
fun BottomGestureGuard(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsBottomHeight(WindowInsets.mandatorySystemGestures)
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    )
}





fun Modifier.overlayTouchBlock(): Modifier = composed {
    clickable(
        indication = null,
        interactionSource = remember { MutableInteractionSource() },
        onClick = {},
    )
}








fun Modifier.prefetchOnPress(videoId: String): Modifier = pointerInput(videoId) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val slop = viewConfiguration.touchSlop
        val scrolled = withTimeoutOrNull(60) {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                if (!change.pressed) return@withTimeoutOrNull false
                if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
            }
            @Suppress("UNREACHABLE_CODE") false
        }
        if (scrolled != true) StreamCache.prefetch(videoId)
    }
}


val LocalVideoMenu = staticCompositionLocalOf<(VideoItem) -> Unit> { {} }

@Composable
fun Thumbnail(
    url: String?,
    modifier: Modifier = Modifier,
    // Was 22, the only radius in the tree with no sibling; a thumbnail is a card.
    radius: Int = 16,
    videoId: String? = null,
    small: Boolean = false,
) {
    val model = remember(url, videoId, small) {
        // Local files (e.g. thumbnails saved with downloads) are used as-is —
        // never rewritten to a remote YouTube URL, they must work offline.
        if (url != null && url.startsWith("file://")) {
            url
        } else {
            val id = videoId ?: url?.let(::ytVideoIdFromThumbUrl)
            when {
                id == null -> url
                small -> rowThumbnailUrl(id)
                else -> sharpenFeedThumbnail(url, id)
            }
        }
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(radius.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

/**
 * A feed placeholder shaped like the cards it stands in for: the 16:9 picture, the avatar and
 * the two text lines, at the card's real height. The first load used to be a spinner in the
 * middle of an empty screen, so the feed jumped from nothing to everything.
 */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val base = c.surfaceContainerHigh
    val pulse = if (reduced) {
        0.6f
    } else {
        val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "skeleton")
        val value by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.75f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(900, easing = Motion.Emphasized),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
            ),
            label = "skeletonPulse",
        )
        value
    }
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(Corners.Card))
                .background(base.copy(alpha = pulse)),
        )
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(base.copy(alpha = pulse)),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Box(
                    Modifier
                        .fillMaxWidth(0.9f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(Corners.Badge))
                        .background(base.copy(alpha = pulse)),
                )
                Spacer(Modifier.height(7.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.55f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(Corners.Badge))
                        .background(base.copy(alpha = pulse)),
                )
            }
        }
    }
}

/** A column of [rows] card skeletons, for a feed that has nothing to show yet. */
@Composable
fun SkeletonFeed(rows: Int = 4, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        repeat(rows) { SkeletonCard() }
    }
}

/**
 * One chip for every filter row in the app. It is the shape the settings chips already used:
 * the selected chip takes the theme accent, the rest sit on surfaceContainerHigh, so a theme
 * change reaches the home filters and the channel tabs too. Before this there were four
 * copies of the same chip with YouTube's black and white written into three of them.
 */
/**
 * The subscribe button: one height, one shape and one label size on every screen. It used to
 * be three buttons - 34dp at radius 18 in the player, 46dp and fully round on the channel
 * page, and a small square one over a Short - so the same action looked like three features.
 */
@Composable
fun SubscribePill(
    subscribed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val container by androidx.compose.animation.animateColorAsState(
        targetValue = if (subscribed) c.secondaryContainer else c.primary,
        animationSpec = motion(androidx.compose.animation.core.tween(200, easing = Motion.Emphasized)),
        label = "subscribeContainer",
    )
    val content by androidx.compose.animation.animateColorAsState(
        targetValue = if (subscribed) c.onSecondaryContainer else c.onPrimary,
        animationSpec = motion(androidx.compose.animation.core.tween(200, easing = Motion.Emphasized)),
        label = "subscribeContent",
    )
    Row(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .height(44.dp)
            .pressable(onClick = onClick)
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (subscribed) {
            FlourishIcon(
                Icons.Rounded.NotificationsActive, null, active = true,
                kind = Flourish.Ring, tint = content, size = 17.dp,
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            if (subscribed) I18n.t("subscribed", "Subscribed") else I18n.t("subscribe", "Subscribe"),
            color = content,
            fontWeight = FontWeight.Bold,
            fontSize = TextSize.Body,
        )
    }
}

@Composable
fun AppChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val background by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) c.primary else c.surfaceContainerHigh,
        animationSpec = motion(androidx.compose.animation.core.tween(180, easing = Motion.Emphasized)),
        label = "chipBackground",
    )
    val foreground by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) c.onPrimary else c.onSurfaceVariant,
        animationSpec = motion(androidx.compose.animation.core.tween(180, easing = Motion.Emphasized)),
        label = "chipForeground",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Corners.Chip))
            .background(background)
            .pressable(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = foreground,
            fontWeight = FontWeight.Bold,
            fontSize = TextSize.Body,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun DurationPill(seconds: Long, modifier: Modifier = Modifier, small: Boolean = false, isLive: Boolean = false) {
    if (isLive) {
        val c = MaterialTheme.colorScheme
        val fontSize = TextSize.Caption
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(Corners.Badge))
                .background(c.error)
                .padding(horizontal = if (small) 5.dp else 6.dp, vertical = if (small) 1.5.dp else 2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
            Text(I18n.t("ui_live", "LIVE"),
                color = Color.White,
                fontSize = fontSize,
                lineHeight = fontSize,
                fontWeight = FontWeight.Bold,
            )
        }
        return
    }
    if (seconds <= 0) return
    val fontSize = TextSize.Caption
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Corners.Badge))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = if (small) 5.dp else 6.dp, vertical = if (small) 1.dp else 2.dp),
    ) {
        Text(
            formatDuration(seconds * 1000),
            color = Color.White,
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Bold,
        )
    }
}





@Composable
fun ChannelAvatar(
    url: String?,
    name: String,
    size: Int = 40,
    selected: Boolean = false,

    ringSlot: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val minPx = remember(size, density) {
        (size.dp.value * density.density * 2f).roundToInt().coerceIn(88, 240)
    }
    val model = remember(url, minPx) { url?.let { sharpenChannelAvatarUrl(normalizeChannelAvatarUrl(it), minPx) } }
    val outer = if (ringSlot) (size + 4).dp else size.dp
    Box(modifier = Modifier.size(outer), contentAlignment = Alignment.Center) {
        if (selected) {
            Box(Modifier.fillMaxSize().border(2.dp, Color.White, CircleShape))
        }
    Box(
        modifier = Modifier.size(size.dp).clip(if (url != null) CircleShape else CookieShape).background(c.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().trimStart('@').take(1).uppercase(),
            color = c.onTertiaryContainer,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (size * 0.4f).sp,
        )
        if (model != null) {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size.dp))
        }
    }
    }
}


@Composable
fun VideoCard(video: VideoItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val menu = LocalVideoMenu.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .prefetchOnPress(video.id)
            .pressable(pressedScale = 0.98f, onLongClick = { menu(video) }, onClick = onClick)
            .padding(bottom = 16.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Thumbnail(
                video.thumbnail,
                Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                radius = 0,
                videoId = video.id,
            )
            DurationPill(video.durationSec, Modifier.align(Alignment.BottomEnd).padding(8.dp), isLive = video.isLive)
            ResumeBar(video.id, Modifier.align(Alignment.BottomStart))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val openChannel = LocalChannelOpener.current
            Box(Modifier.pressable(enabled = video.channelUrl != null) { video.channelUrl?.let(openChannel) }) {
                ChannelAvatar(video.feedAvatar(), video.channel, size = 36)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    video.title.bidiIsolated(),
                    fontWeight = FontWeight.Normal,
                    fontSize = TextSize.Body,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    metaLine(video.channel, video.views, video.uploaded, video.isLive),
                    color = c.onSurfaceVariant,
                    fontSize = TextSize.Secondary,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp).minimumInteractiveComponentSize()
                    .pressable(onClick = { menu(video) }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = "Options",
                    tint = c.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}


@Composable
fun VideoRow(video: VideoItem, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val menu = LocalVideoMenu.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .prefetchOnPress(video.id)
            .pressable(pressedScale = 0.97f, onLongClick = { menu(video) }, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(140.dp)) {
            Thumbnail(
                video.thumbnail,
                Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                radius = 16,
                videoId = video.id,
                small = true,
            )
            DurationPill(video.durationSec, Modifier.align(Alignment.BottomEnd).padding(6.dp), small = true, isLive = video.isLive)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(video.title, fontWeight = FontWeight.Bold, fontSize = TextSize.Body, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            val viewsLabel = if (video.isLive) {
                video.views.takeIf { it >= 0 }?.let { "${formatCount(it)} watching" } ?: "Live"
            } else {
                video.views.takeIf { it >= 0 }?.let { "${formatCount(it)} views" }
            }
            Text(
                listOfNotNull(video.channel.ifBlank { null }, viewsLabel).joinToString(" · "),
                color = c.onSurfaceVariant,
                fontSize = TextSize.Secondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}


@Composable
fun ResumeBar(videoId: String, modifier: Modifier = Modifier) {
    val progress = ResumeStore.progress(videoId) ?: return
    val c = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.45f))) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(c.primary))
    }
}



@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(72.dp).clip(SunnyShape).background(c.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.onPrimaryContainer, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(title, fontFamily = RoundedHeavy, fontWeight = FontWeight.ExtraBold, fontSize = TextSize.CardTitle, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, color = c.onSurfaceVariant, fontSize = TextSize.Body, lineHeight = 20.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = MaterialTheme.colorScheme
    val ink = if (enabled) c.onPrimary else c.onSurfaceVariant
    Row(
        modifier = Modifier
            .pressable(enabled = enabled, onClick = onClick)
            .height(44.dp)
            .clip(CircleShape)
            .background(if (enabled) c.primary else c.surfaceContainerHigh)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = ink, fontWeight = FontWeight.Bold, fontSize = TextSize.Body)
    }
}



fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    // Fixed to Latin digits: the default locale is the app's language, and with an Arabic
    // locale "%d" formats Arabic-Indic digits, so a duration read ٥:٣٠ while the count next
    // to it read 5. One convention, everywhere.
    return if (h > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", m, s)
    }
}

fun formatCount(n: Long): String {
    val lang = LanguageSettings.effectiveLanguageCode()
    if (lang == "hi") {
        return when {
            n < 1_000 -> n.toString()
            n < 100_000 -> trimmed(n / 1_000.0) + " हज़ार"
            n < 10_000_000 -> trimmed(n / 100_000.0) + " लाख"
            else -> trimmed(n / 10_000_000.0) + " करोड़"
        }
    }
    // Arabic reads its own scale words: "1.2M" is not Arabic, "1.2 مليون" is.
    if (lang == "ar") {
        return when {
            n < 1_000 -> n.toString()
            n < 1_000_000 -> trimmed(n / 1_000.0) + " ألف"
            n < 1_000_000_000 -> trimmed(n / 1_000_000.0) + " مليون"
            else -> trimmed(n / 1_000_000_000.0) + " مليار"
        }
    }
    return when {
        n < 1_000 -> n.toString()
        n < 1_000_000 -> trimmed(n / 1_000.0) + "K"
        n < 1_000_000_000 -> trimmed(n / 1_000_000.0) + "M"
        else -> trimmed(n / 1_000_000_000.0) + "B"
    }
}


fun formatStatCount(n: Long): String = when (LanguageSettings.effectiveLanguageCode()) {
    // The short scale words differ per language, so the stat counters reuse formatCount.
    "ar", "hi" -> formatCount(n)
    else -> formatStatCountLatin(n)
}

private fun formatStatCountLatin(n: Long): String = when {
    n < 1_000 -> n.toString()
    n < 1_000_000 -> statCompact(n / 1_000.0, "K")
    n < 1_000_000_000 -> statCompact(n / 1_000_000.0, "M")
    else -> statCompact(n / 1_000_000_000.0, "B")
}

@Composable
fun ChannelNameWithBadge(
    name: String,
    verified: Boolean,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 20.sp,
    maxLines: Int = 2,
    letterSpacing: TextUnit = TextUnit.Unspecified,
) {
    val c = MaterialTheme.colorScheme
    val badge = if (fontSize >= 22.sp) 18.dp else 16.dp
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            modifier = Modifier.weight(1f, fill = false),
            fontFamily = RoundedHeavy,
            fontWeight = FontWeight.ExtraBold,
            fontSize = fontSize,
            letterSpacing = letterSpacing,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (verified) {
            Spacer(Modifier.width(5.dp))
            Icon(Icons.Rounded.Verified, "Verified", Modifier.size(badge), tint = c.onSurfaceVariant)
        }
    }
}

/**
 * Arabic counts in four forms (1, 2, 3–10, 11+), the way the "time ago" strings already do.
 * A single label gave "3 مشترك", which is not what an Arabic speaker reads.
 */
private val ARABIC_COUNT_FORMS = mapOf(
    "subscribers" to listOf("مشترك", "مشتركين", "مشتركين", "مشترك"),
    "videos" to listOf("فيديو", "فيديوين", "فيديوهات", "فيديو"),
    "views" to listOf("مشاهدة", "مشاهدتين", "مشاهدات", "مشاهدة"),
    "likes" to listOf("إعجاب", "إعجابين", "إعجابات", "إعجاب"),
)

private fun arabicCountForm(count: Long, forms: List<String>): String = when {
    count == 1L -> forms[0]
    count == 2L -> forms[1]
    count % 100 in 3..10 -> forms[2]
    else -> forms[3]
}

/** "1.2 ألف مشترك" / "120K subscribers": number plus the right word for that number. */
fun statLine(count: Long, key: String, english: String): String {
    val forms = ARABIC_COUNT_FORMS[key]
    val word = if (forms != null && LanguageSettings.effectiveLanguageCode() == "ar") {
        arabicCountForm(count, forms)
    } else {
        I18n.t(key, english)
    }
    return "${formatStatCount(count)} $word"
}

fun channelStatLine(subscribers: Long, videoCount: Long): String = listOfNotNull(
    subscribers.takeIf { it > 0 }?.let { statLine(it, "subscribers", "subscribers") },
    videoCount.takeIf { it > 0 }?.let { statLine(it, "videos", "videos") },
).joinToString(" · ")

private fun trimmed(v: Double): String =
    if (v >= 100 || v == Math.floor(v)) {
        v.toLong().toString()
    } else {
        String.format(java.util.Locale.US, "%.1f", v).removeSuffix(".0")
    }

private fun statCompact(v: Double, suffix: String): String {
    val text = when {
        v >= 100 -> String.format(java.util.Locale.US, "%.0f", v)
        v >= 10 -> String.format(java.util.Locale.US, "%.1f", v)
        else -> String.format(java.util.Locale.US, "%.2f", v)
    }
    // Only the fraction is trimmed. trimEnd('0') also ate the zeros of a whole number, so
    // 100,000 came out as "1K" and 200,000 as "2K" in every Latin locale.
    val trimmed = if (text.contains('.')) text.trimEnd('0').trimEnd('.') else text
    return trimmed + suffix
}

/**
 * Wraps a run of text in Unicode first-strong isolates (U+2068 ... U+2069).
 *
 * Without them a Latin title, a number or a channel name inside an Arabic paragraph takes part
 * in the paragraph's direction: the words around it reorder, a "·" jumps to the wrong end, and
 * "71.6 مليون" reads with the number detached from what it counts. The isolate tells the text
 * engine to lay the run out by its own first strong character and put it back as one block.
 */
fun String.bidiIsolated(): String = if (isEmpty()) "" else "\u2068$this\u2069"

fun metaLine(channel: String, views: Long, uploaded: String?, isLive: Boolean = false): String =
    metaLineRaw(channel, views, uploaded, isLive).bidiIsolated()

private fun metaLineRaw(channel: String, views: Long, uploaded: String?, isLive: Boolean): String =
    if (isLive) {
        listOfNotNull(
            channel.ifBlank { null },
            views.takeIf { it >= 0 }?.let { "${formatCount(it)} ${I18n.t("watching", "watching")}" } ?: I18n.t("live_now", "Live now"),
        ).joinToString(" · ")
    } else {
        listOfNotNull(
            channel.ifBlank { null },
            views.takeIf { it >= 0 }?.let { statLine(it, "views", "views") },
            uploaded?.ifBlank { null }?.let { I18n.translateTimeAgo(it) },
        ).joinToString(" · ")
    }

@Composable
fun CommunityCard(post: CommunityPost, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelAvatar(post.avatar, post.author, size = 36)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(post.author, fontWeight = FontWeight.Bold, fontSize = TextSize.Body)
                post.published?.let {
                    Text(it, color = c.onSurfaceVariant, fontSize = TextSize.Secondary)
                }
            }
        }
        if (post.text.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(post.text, fontSize = TextSize.Body, lineHeight = 20.sp)
        }
        if (!post.image.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Thumbnail(post.image, Modifier.fillMaxWidth().aspectRatio(16f / 9f), radius = 12)
        }
        if (post.likes != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ThumbUp, contentDescription = "Likes", tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(post.likes, color = c.onSurfaceVariant, fontSize = TextSize.Secondary, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineVariant.copy(alpha = 0.3f)))
    }
}

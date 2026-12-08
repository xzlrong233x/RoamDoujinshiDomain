package com.xlrr.roambendom.ui.detailScreen

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.LocalPlatformContext
import com.xlrr.roambendom.LocalSharedTransitionScope
import com.xlrr.roambendom.clipEntryOf
import com.xlrr.roambendom.config.ConfigUtil
import com.xlrr.roambendom.data.*
import com.xlrr.roambendom.data.pixiv.UgoiraMetadata
import com.xlrr.roambendom.manager.HistoryDataManager
import com.xlrr.roambendom.model.detail.PIXIVDetailModel
import com.xlrr.roambendom.model.search.SearchParameterModel
import com.xlrr.roambendom.nav.Routes
import com.xlrr.roambendom.network.NetHelper
import com.xlrr.roambendom.network.UrlWithSize
import com.xlrr.roambendom.network.defaultImageRequest
import com.xlrr.roambendom.ui.Preload
import com.xlrr.roambendom.ui.ThumbDialog
import com.xlrr.roambendom.utils.*
import com.xlrr.roambendom.utils.MthUtil.adaptiveSize
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import net.engawapg.lib.zoomable.ZoomState
import net.engawapg.lib.zoomable.rememberZoomState
import net.engawapg.lib.zoomable.zoomable
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import roambendom.composeapp.generated.resources.*
import kotlin.math.min

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AskUrlWayDialog(url: String?, change: (String?) -> Unit) {
    url?.let {
        val handler = LocalUriHandler.current
        val clipboard = LocalClipboard.current
        val cs = rememberCoroutineScope()
        Dialog(
            onDismissRequest = {change(null)},
        ) {
            Card(
                Modifier.fillMaxWidth().widthIn(max = 420.dp)
                    .height((min(LocalWindowSize.current.height.value * 0.85f, 280f)).dp)
            ) {
                Scaffold(
                    Modifier.fillMaxSize().padding(16.dp),
                    topBar = {
                        Text(stringResource(Res.string.outside_url_title), style = MaterialTheme.typography.headlineMedium)
                    },
                    bottomBar = {
                        FlowRow(
                            Modifier.fillMaxWidth().background(CardDefaults.cardColors().containerColor),
                            Arrangement.spacedBy(4.dp, Alignment.End)
                        ) {
                            TextButton(
                                onClick = {
                                    cs.launch {
                                        clipboard.setClipEntry(clipEntryOf(it))
                                        change(null)
                                    }
                                }
                            ) {
                                Text(stringResource(Res.string.copy))
                            }
                            TextButton(
                                onClick = {
                                    handler.openUri(it)
                                    change(null)
                                }
                            ) {
                                Text(stringResource(Res.string.open))
                            }
                            TextButton(
                                onClick = {
                                    change(null)
                                }
                            ) {
                                Text(stringResource(Res.string.cancel))
                            }
                        }
                    },
                    containerColor = CardDefaults.cardColors().containerColor,
                ) {pd ->
                    Column(Modifier.fillMaxSize().padding(pd)) {
                        SelectionContainer(Modifier.padding(top = 8.dp)) {
                            Text(url, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(stringResource(Res.string.outside_url_body), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun ImageDialog(
    urlWithSize: UrlWithSize?,
    onDismiss: () -> Unit,
    zm: ZoomState,
    ugoiraMetadata: UgoiraMetadata? = null,
    realLoad: SnapshotStateList<String>
) {
    val screenWidth = with(LocalDensity.current) {
        LocalWindowSize.current.width.toPx()
    }
    val screenHeight = with(LocalDensity.current) { LocalWindowSize.current.height.toPx()}
    val fcq = remember { FocusRequester() }

    with(LocalSharedTransitionScope.current) {
        AnimatedContent(urlWithSize, transitionSpec = {
            fadeIn() togetherWith fadeOut()
        }, label = "image-dialog") { uws ->
            Box(
                Modifier.fillMaxSize().onPreviewKeyEvent {
                    if (it.key == Key.Escape && it.type == KeyEventType.KeyUp) {
                        onDismiss()
                        return@onPreviewKeyEvent true
                    }
                    false
                }
            ) {
                if (uws != null) {
                    DisposableEffect(Unit) {
                        GlobalData.requestToHideRailBtn()
                        onDispose {
                            GlobalData.requestToShowRailBtn()
                        }
                    }
                    val n by remember(realLoad) {
                        derivedStateOf {
                            realLoad.contains(uws.url)
                        }
                    }
                    Box(Modifier.fillMaxSize().focusRequester(fcq).focusable().clickable {
                        onDismiss()
                    }.background(Color.Black.copy(alpha = 0.75f)), Alignment.Center) {
                        SharedImage(uws, Modifier.sharedElement(
                            rememberSharedContentState(uws.url.split("/").last()),
                            this@AnimatedContent,
                        ).run {
                            if (screenWidth > screenHeight) fillMaxHeight()
                            else fillMaxWidth()
                        }.zoomable(
                            zm,
                            onTap = {
                                onDismiss()
                            }
                        ), n, ugoiraMetadata)
                        Row(Modifier.align(Alignment.BottomEnd).padding(14.dp)) {
                            Coil3SaveImageButton(
                                defaultImageRequest(
                                    if (n && uws.oriUrl.isNotEmpty()) uws.oriUrl else uws.url,
                                    LocalPlatformContext.current
                                ).run {
                                    ugoiraMetadata?.let {
                                        return@run newBuilder().also { ib->ib.extras[framesKey] = it.frames }.build()
                                    }
                                    return@run this
                                },
                                painterResource(Res.drawable.img_download_icon)
                            )
                        }
                        if (!n) {
                            Row(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                                Button({ realLoad.add(uws.url) },
                                    colors = ButtonDefaults.buttonColors().copy(
                                        Color.Gray.copy(alpha = 0.75f)
                                    )) {
                                    Text(stringResource(Res.string.load_ori), color = Color.White)
                                }
                            }
                        }
                    }
                    SideEffect {
                        fcq.requestFocus()
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedImage(
    uws: UrlWithSize,
    modifier: Modifier,
    ori: Boolean = false,
    ugoiraMetadata: UgoiraMetadata? = null,
    onSizeKnown: ((Int, Int) -> Unit)? = null
) {
    val ur = if (!ori || uws.oriUrl.isEmpty()) uws.url else uws.oriUrl
    ProgressiveImage(
        defaultImageRequest(
            ur,
            LocalPlatformContext.current
        ).run {
            ugoiraMetadata?.let {
                return@run newBuilder().also { ib->ib.extras[framesKey] = it.frames }.build()
            }
            return@run this
        },
        modifier,
        width = uws.w.toFloat(),
        height = uws.h.toFloat(),
        onSizeKnown = onSizeKnown
    )
}

private fun LazyListScope.imagesOrAnimatedImage(
    info: ArtworkInfo,
    pageSizes: SnapshotStateList<UrlWithSize>,
    screenWidth: Float,
    screenHeight: Float,
    showAllPage: Boolean,
    click: (UrlWithSize) -> Unit,
    boxItem: @Composable (Int) -> Unit
) {
    if (info.ugoiraMetadata == null) {
        items(
            if (!showAllPage) 1 else info.page,
            { "ImgPage$it" }) {
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                pageSizes[it].let { uws ->
                    SharedImage(uws, Modifier.adaptiveSize(
                        screenWidth,
                        screenHeight,
                        uws.w.toFloat(),
                        uws.h.toFloat(),
                        LocalDensity.current,
                    ).clickable {
                        click(uws)
                    },
                        onSizeKnown = { w, h ->
                            if (!(pageSizes[it].w == w && pageSizes[it].h == h)) {
                                pageSizes[it] = pageSizes[it].copy(w = w, h = h)
                            }
                        }
                    )
                }

                boxItem(it)
            }
        }
    } else {
        item {
            info.ugoiraMetadata?.let {
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    val u = UrlWithSize(
                        it.src,
                        it.width,it.height, it.originalSrc
                    )
                    SharedImage(u, Modifier.run {
                        if (screenWidth >= screenHeight) {
                            height(with(LocalDensity.current) {screenHeight.dp})
                        } else {
                            width(with(LocalDensity.current) {screenWidth.dp})
                        }
                    }.clickable {
                        click(u)
                    }, ugoiraMetadata = it)
                }
            }
        }
    }
}

val PIXIV_DETAIL_MAIN_HORIZONTAL = 12.dp
val PIXIV_DETAIL_MAIN = 1104.dp
val PIXIV_LINK_COLOR = Color(0, 150, 250)

@Composable
fun PIXIVDetail(details: PIXIVDetailModel) {
    val state = rememberLazyListState()
    val context = LocalPlatformContext.current
    val tm = rememberTextMeasurer(0)
    val preload = remember { Preload(context, tm) }
    DisposableEffect(Unit) {
        onDispose {
            preload.clear()
        }
    }
    val screenWidth = with(LocalDensity.current) {
        (LocalWindowSize.current.width.coerceIn(null, PIXIV_DETAIL_MAIN) - PIXIV_DETAIL_MAIN_HORIZONTAL * 2).toPx()
    }
    val ss = rememberCoroutineScope()
    val screenHeight = with(LocalDensity.current) { LocalWindowSize.current.height.toPx()}
    val isThereImg by remember(state) {
        derivedStateOf {
            state.layoutInfo.visibleItemsInfo.any {
                it.key.toString().contains("ImgPage")
            }
        }
    }
    var thumbExpand by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var urlWithSize: UrlWithSize? by remember { mutableStateOf(null) }
    val zoom = rememberZoomState()
    val fcq = remember { FocusRequester() }
    val rlPage = remember { mutableStateListOf<String>() }
    var processUrl: String? by remember { mutableStateOf(null) }

    val pageSizes = remember(details.content) {
        mutableStateListOf<UrlWithSize>().also { list ->
            details.content?.pageUrls?.forEach { list.add(UrlWithSize.parse(it)) }
        }
    }

    LaunchedEffect(state) {
        snapshotFlow { state.maxVisibleItem() }
            .filter { it?.key.toString().contains("ImgPage") }
            .distinctUntilChanged()
            .collect {
                page = ("\\d+".toRegex().find(it?.key.toString())?.value?.toInt() ?: 0)
            }

    }
    LaunchedEffect(page) {
        details.content?.let {
            preload.preload(it.pageUrls.map { s -> UrlWithSize.parse(s).url }, page,)
        }
    }
    LaunchedEffect(details.loading) {
        if (!details.loading && details.error == null) {
            details.content?.let {
                HistoryDataManager.addItem(details.searchItemData.fillSelfIfDefective(it), true)
            }
        }
    }

    var showAllPage by remember { mutableStateOf(false) }
    Box() {
        if (!details.loading && details.content != null) {
            Box(Modifier.align(Alignment.TopCenter).focusRequester(fcq).focusable()
                .onPreviewKeyEvent {
                    if (ConfigUtil.enableVolumeTurn.value) {
                        if (it.type == KeyEventType.KeyUp) {
                            var dt = 0
                            if (it.key == Key.VolumeDown) {
                                dt = 1
                            } else if (it.key == Key.VolumeUp) {
                                dt = -1
                            }
                            val n = (page + dt).coerceIn(0, details.content?.page)
                            if (n != page && showAllPage) {
                                ss.launch {
                                    state.animateScrollToItem(n)
                                }
                                return@onPreviewKeyEvent true
                            }
                        }
                        else if ((it.key == Key.VolumeDown || it.key == Key.VolumeUp)) {
                            return@onPreviewKeyEvent true
                        }
                    }
                    false
                }) {
                Surface(
                    Modifier.width(PIXIV_DETAIL_MAIN).widthIn(0.dp, PIXIV_DETAIL_MAIN)
                        .padding(PIXIV_DETAIL_MAIN_HORIZONTAL, 0.dp).align(Alignment.TopCenter),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    LazyColumn(Modifier, state) {
                        imagesOrAnimatedImage(
                            details.content!!, pageSizes,
                            screenWidth,
                            screenHeight,
                            showAllPage,
                            {
                                if (urlWithSize == null) {
                                    urlWithSize = it
                                }
                            }
                        ) {
                            if (!showAllPage && it == 0 && (details.content?.page ?: 0) > 1) {
                                Button(
                                    {
                                        showAllPage = true
                                        ss.launch {
                                            state.animateScrollToItem(0)
                                        }
                                    }, Modifier.align(Alignment.BottomCenter)
                                ) {
                                    Text(stringResource(Res.string.load_all))
                                }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth()) {
                                IconButton({
                                    if (details.content == null) {
                                        return@IconButton
                                    }
                                    GlobalData.nav.push(Routes.Artwork(details.content!!.copy()) { i ->
                                        HistoryDataManager.changeItemPage(
                                            details.searchItemData.uid(),
                                            i
                                        )
                                    })
                                }, enabled = details.content?.ugoiraMetadata == null) {
                                    Icon(
                                        painterResource(Res.drawable.book),
                                        "read in artwork view screen"
                                    )
                                }
                                LoveButton(
                                    details.searchItemData,
                                    details.content,
                                    Modifier
                                )
                                MultiDownloadButton(details)
                            }
                        }
                        item("Title") {
                            SelectionContainer {
                                Text(
                                    details.searchItemData.title.ifEmpty { details.content?.title.toString() },
                                    Modifier.padding(6.dp, 0.dp),
                                    style = MaterialTheme.typography.headlineMedium
                                )
                            }
                        }
                        pixivDescription(details) {
                            processUrl = it
                        }
                        pixivTags(details)
                        item("IdText") {
                            SelectionContainer {
                                Text(
                                    "#${details.searchItemData.id}",
                                    Modifier.padding(6.dp, 2.dp),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                        item("LikeCount") {
                            SelectionContainer {
                                Text(
                                    stringResource(Res.string.favorite_count).format(details.content?.likeCount ?: ""),
                                    Modifier.padding(6.dp, 2.dp)
                                )
                            }
                        }
                        item("Time") {
                            SelectionContainer {
                                Text(
                                    TimeUtil.formatTime(details.content!!.time),
                                    Modifier.padding(6.dp, 0.dp)
                                )
                            }
                        }
                        pixivAuthor(details)
                        item("line1") {
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        }
                        item("recommends") {
                            Box(Modifier.fillMaxWidth()) {
                                Button({
                                    GlobalData.nav.pushRecommend(details)
                                }, Modifier.align(Alignment.Center).padding(vertical = 12.dp)) {
                                    Text(stringResource(Res.string.load_recommend))
                                }
                            } // TODO: 单页面加载。
                        }
                    }
                }
                if (isThereImg && showAllPage) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd)
                            .padding(0.dp, 2.dp).semantics { role = Role.Button },
                        color = Color(0f, 0f, 0f, 0.5f), contentColor = Color.White,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                        onClick = { thumbExpand = !thumbExpand },
                        enabled = details.content?.thumbUrls?.isNotEmpty() == true
                    ) {
                        Text(
                            "${page + 1} / ${details.content?.page}",
                            modifier = Modifier.padding(4.dp, 2.dp),
                            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            if (thumbExpand) {
                ThumbDialog(details.content?.thumbUrls ?: listOf(), {
                    ss.launch { state.animateScrollToItem(it) }
                }, { thumbExpand = false })
            }
            ImageDialog(urlWithSize,
                {
                    urlWithSize = null
                    ss.launch { zoom.reset() }
                },
                zoom, details.content?.ugoiraMetadata, rlPage)
            SideEffect {
                if (urlWithSize == null) {
                    fcq.requestFocus()
                }
            }
            AskUrlWayDialog(processUrl) {
                processUrl = it
            }
        }
    }
}

private fun LazyListScope.pixivTags(details: PIXIVDetailModel) {
    item("Tags") {
        SelectionContainer {
            FlowRow(
                Modifier.fillMaxWidth().padding(6.dp, 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                details.content?.let { ct ->
                    if (ct.restriction != CRestriction.Normal) {
                        Text(ct.restriction.toString(), fontWeight = FontWeight.Bold,
                            color = ct.restriction.getColor())
                    }
                    if (ct.ai) {
                        Text(stringResource(Res.string.ai_gen), fontWeight = FontWeight.Bold)
                    }
                    ct.tags.forEach {
                        if (!it.name.contains("R-18G*".toRegex())) {
                            Text(buildAnnotatedString {
                                withStyle(style = SpanStyle(fontSize = MaterialTheme.typography.bodyMedium.fontSize)) {
                                    append("#${it.name}")
                                }
                                addLink(LinkAnnotation.Clickable(
                                    "jump",
                                    TextLinkStyles(
                                        SpanStyle(color = PIXIV_LINK_COLOR)
                                    )
                                ) { _ ->
                                    GlobalData.nav.push(
                                        Routes.Root.Search(
                                            SearchParameterModel(it.name).config {
                                                searchTarget.setAll(1)
                                            }
                                        )
                                    )
                                },1,"#${it.name}".length)
                                it.translatedName?.let { name ->
                                    withStyle(style = SpanStyle(Color.Gray, MaterialTheme.typography.labelSmall.fontSize)) {
                                        append(name)
                                    }
                                }
                            })
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.pixivAuthor(details: PIXIVDetailModel) {
    item("Author") {
        SelectionContainer {
            details.content?.let {
                Text(
                    buildAnnotatedString {
                        append("${it.authors.first()} (${it.authors.last()})")
                        addLink(
                            LinkAnnotation.Clickable(
                                "author",
                                TextLinkStyles(
                                    SpanStyle(color = PIXIV_LINK_COLOR),
                                )
                            ) { _ ->
                                GlobalData.nav.pushAuthorSearch(
                                    it.authors.last(),
                                    it.authors.first()
                                )
                            }, 0, it.authors.first().length
                        )
                    },
                    Modifier.padding(6.dp, 6.dp)
                )
            }
        }
    }
}

private fun LazyListScope.pixivDescription(
    details: PIXIVDetailModel,
    clickLink: (href: String) -> Unit
) {
    item("Description") {
        val template = stringResource(Res.string.pixiv_illust_link_label)
        var over by rememberSaveable { mutableStateOf(false) }
        var more by rememberSaveable { mutableStateOf(false) }
        val annDes = remember {
            buildAnnotatedString {
                NetHelper.handleHTMLString(details.content?.description.toString()).forEach {
                    when (it) {
                        TaggedLabel.LineBreaker -> append("\n")
                        is TaggedLabel.Link -> {
                            val mt = "pixiv://(.+?)/(\\d+)".toRegex().find(it.href)
                            if (mt != null) {
                                when (mt.groups[1]?.value) {
                                    "illusts" -> {
                                        val id = mt.groups[2]?.value.toString()
                                        val s = template.format(id)
                                        append(s)
                                        addLink(
                                            LinkAnnotation.Clickable(
                                                "url(${it.href})",
                                                TextLinkStyles(
                                                    SpanStyle(color = PIXIV_LINK_COLOR)
                                                )
                                            ) { _ ->
                                                GlobalData.nav.pushDetail(id, CSources.PIXIV)
                                            }, length - s.length, length
                                        )
                                    }
                                    "novels" -> TODO("小说功能待实现")
                                }
                            } else {
                                val lens = it.text.length
                                append(it.text)
                                addLink(
                                    LinkAnnotation.Clickable(
                                        "url(${it.href})",
                                        TextLinkStyles(
                                            SpanStyle(color = PIXIV_LINK_COLOR)
                                        )
                                    ) { _ ->
                                        clickLink(it.href)
                                    }, length - lens, length
                                )
                            }
                        }
                        is TaggedLabel.PlainText -> append(it.text)
                    }
                }
            }
        }
        val s = stringResource(Res.string.load_more)
        val b = isSystemInDarkTheme()
        val showMore = remember {
            buildAnnotatedString {
                append(s)
                addLink(
                    LinkAnnotation.Clickable(
                        tag = "link",
                        styles = TextLinkStyles(
                            SpanStyle((if (b) Color.White else Color.Black).copy(0.5f))
                        )
                    ) {
                        more = true
                        over = false
                    }, start = 0, end = s.length
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(8.dp, 3.dp)) {
            SelectionContainer {
                Text(
                    annDes,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (more) Int.MAX_VALUE else 6,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = {
                        over = it.hasVisualOverflow
                    },
                    modifier = Modifier.animateContentSize()
                )
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                CtrlAnimatedVisibility(
                    over,
                    enter = fadeIn(),
                ) {
                    Text(showMore)
                }
            }
        }
    }
}
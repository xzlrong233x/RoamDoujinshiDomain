package com.xlrr.roambendom.ui

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import com.xlrr.roambendom.LocalSharedTransitionScope
import com.xlrr.roambendom.config.ConfigUtil
import com.xlrr.roambendom.config.LocalPlatformForUI
import com.xlrr.roambendom.model.search.SearchParameterModel
import com.xlrr.roambendom.network.JMNHLinkSearch
import com.xlrr.roambendom.utils.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import roambendom.composeapp.generated.resources.Res
import roambendom.composeapp.generated.resources.click_reload
import roambendom.composeapp.generated.resources.error_info
import roambendom.composeapp.generated.resources.nothing
import roambendom.composeapp.generated.resources.search_no_more

private val StaggeredGridCrossAxisSpacing = 2.dp

@Composable
private fun LoadingIndexer(spm: SearchParameterModel, ss: CoroutineScope) {
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        if (spm.error == null) {
            if (spm.completed) {
                Text(stringResource(Res.string.search_no_more).format(spm.page))
            } else {
                CircularProgressIndicator()
            }
        } else {
            spm.error?.let {
                CenterColumnInfo {
                    Text(stringResource(Res.string.error_info).format(it.message))
                    Button({
                        ss.launch {
                            spm.reload()
                        }
                    }) {
                        Text(stringResource(Res.string.click_reload))
                    }
                }
            }
        }
    }
}

@Composable
fun InfiniteScrollStaggeredGrid(modifier: Modifier, state: LazyStaggeredGridState, searchParameterModel: SearchParameterModel,
                       header: (@Composable () -> Unit)? = null,
                       main: (LazyStaggeredGridScope.(SearchParameterModel) -> Unit) = { spm ->
                           items(spm.content.toList(), {it.id}) {
                               with(LocalSharedTransitionScope.current) {
                                   ShowSearchItem(it, true)
                               }
                           }
                       }, load: @Composable ((SearchParameterModel, CoroutineScope) -> Unit)? =
                           {p1,p2 -> LoadingIndexer(p1,p2) },
                       ss: CoroutineScope = rememberCoroutineScope(), columns: StaggeredGridCells) {
    val shouldLoadMore = remember {
        derivedStateOf {
            val layoutInfo = state.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()

            // 确保列表不为空且不在加载中，且最后一个可见项接近末尾
            !searchParameterModel.loading && !searchParameterModel.completed
                    && lastVisibleItem != null && lastVisibleItem.index >= totalItems - 1
                    && lastVisibleItem.key == "nextLoading"
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { shouldLoadMore.value }
            .filter { it }          // 只处理 true 的情况
            .collect {
                searchParameterModel.request()
            }
    }

    val ty = LocalPlatformForUI.current
    Box(Modifier.widthIn(0.dp, 1272.dp)) {
        LazyVerticalStaggeredGrid(
            columns,
            modifier,
            horizontalArrangement = Arrangement.spacedBy(StaggeredGridCrossAxisSpacing, Alignment.CenterHorizontally),
            verticalItemSpacing = 4.dp,
            state = state
        ) {
            if (header != null) {
                item("head", span = StaggeredGridItemSpan.FullLine) {
                    header()
                }
            }
            if (searchParameterModel.content.isNotEmpty() && !searchParameterModel.isFullLoading(ty)) {
                main(searchParameterModel)
                if (load != null) {
                    item(
                        if (searchParameterModel.completed) "bottom" else "nextLoading",
                        span = StaggeredGridItemSpan.FullLine
                    ) {
                        load(searchParameterModel, ss)
                    }
                }
            }
        }
    }
}

@Composable
fun InfiniteScrollList(modifier: Modifier, state: LazyListState, searchParameterModel: SearchParameterModel,
                       header: (@Composable () -> Unit)? = null,
                       main: (LazyListScope.(SearchParameterModel) -> Unit) = {spm ->
                           items(spm.content.toList(), {it.id}) {
                               with(LocalSharedTransitionScope.current) {
                                   ShowSearchItem(it, false)
                               }
                           }
                       }, load: @Composable ((SearchParameterModel, CoroutineScope) -> Unit)? =
                           {p1,p2 -> LoadingIndexer(p1,p2) },
                       ss: CoroutineScope = rememberCoroutineScope()) {
    val shouldLoadMore = remember {
        derivedStateOf {
            val layoutInfo = state.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()

            // 确保列表不为空且不在加载中，且最后一个可见项接近末尾
            !searchParameterModel.loading && !searchParameterModel.completed
                    && lastVisibleItem != null && lastVisibleItem.index >= totalItems - 1
                    && lastVisibleItem.key == "nextLoading"
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { shouldLoadMore.value }
            .filter { it }          // 只处理 true 的情况
            .collect {
                searchParameterModel.request()
            }
    }

    val ty = LocalPlatformForUI.current
    LazyColumn(modifier, state, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (header != null) {
            item(key = "head") {
                header()
            }
        }
        if (searchParameterModel.content.isNotEmpty() && !searchParameterModel.isFullLoading(ty)) {
            main(searchParameterModel)
            if (load != null) {
                item(if (searchParameterModel.completed) "bottom" else "nextLoading") {
                    load(searchParameterModel, ss)
                }
            }
        }
    }
}

@Composable
fun SearchContent(modifier: Modifier,searchParameterModel: SearchParameterModel, columns: StaggeredGridCells,
                  useList: Boolean = true,
                  header: (@Composable () -> Unit)? = null,
                  listMain: (LazyListScope.(SearchParameterModel) -> Unit) = {spm ->
                      items(spm.content.distinct(), {it.id}) {
                          with(LocalSharedTransitionScope.current) {
                              ShowSearchItem(it, false)
                          }
                      }
                  }, gridMain: (LazyStaggeredGridScope.(SearchParameterModel) -> Unit) = {spm ->
                      items(spm.content.distinct(), {it.id}) {
                          with(LocalSharedTransitionScope.current) {
                              ShowSearchItem(it, true)
                          }
                      }
                  },
                  load: @Composable ((SearchParameterModel, CoroutineScope) -> Unit) = {p1,p2 ->
                      LoadingIndexer(p1,p2)
                  },
                  ss: CoroutineScope = rememberCoroutineScope()) {
    if (useList) {
        val lstate = searchParameterModel.scrollState as? LazyListState ?: rememberLazyListState()
        SideEffect {
            searchParameterModel.scrollState = lstate
            GlobalData.forListState = lstate
        }
        InfiniteScrollList(modifier, lstate, searchParameterModel, header, listMain, load, ss)
    } else {
        // 在列数改变时重建State
        val laneCount = (columns as? MaxSize)
            ?.laneCount(LocalDensity.current, StaggeredGridCrossAxisSpacing)
        val lstate = remember(laneCount) {
            val old = searchParameterModel.scrollState as? LazyStaggeredGridState
            LazyStaggeredGridState(
                initialFirstVisibleItemIndex = old?.firstVisibleItemIndex ?: 0,
                initialFirstVisibleItemOffset = old?.firstVisibleItemScrollOffset ?: 0
            )
        }
        SideEffect {
            searchParameterModel.scrollState = lstate
            GlobalData.forListState = lstate
        }
        InfiniteScrollStaggeredGrid(modifier, lstate, searchParameterModel, header, gridMain, load, ss, columns)
    }
}

@Composable
fun StandardSearchLikeWithUp(searchParameterModel: SearchParameterModel,
                         modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val ss = rememberCoroutineScope()
    val platformContext = LocalPlatformContext.current
    val showBtn by remember(GlobalData.forListState) {
        derivedStateOf {
            GlobalData.forListState != null
                    && GlobalData.forListState?.scrollIndicatorState?.scrollOffset?.let { it > 0 } == true
        }
    }

    LaunchedEffect(Unit) {
        if (searchParameterModel.content.isEmpty() && !searchParameterModel.completed) {
            searchParameterModel.extra[JMNHLinkSearch.EXTRA_CONTEXT] = platformContext
            searchParameterModel.reload()
        }
    }

    Scaffold(
        modifier.fillMaxSize(),
        floatingActionButton = {
            if (showBtn) { //TODO: 先占位，以后再改
                FloatingActionButton({ ss.launch { GlobalData.forListState?.animateScrollBy(-Float.MAX_VALUE) } }) {
                    Text("UP")
                }
            }
        },
        contentWindowInsets = WindowInsets()
    ) {pd ->
        CtrlPullToRefreshBox(
            searchParameterModel.loading && searchParameterModel.refreshing,
            {ss.launch { searchParameterModel.refresh() }},
            Modifier.fillMaxSize().padding(pd),
            contentAlignment =  Alignment.TopCenter
        ) {
            content()
            if (searchParameterModel.isFullLoading()) {
                CenterCircular()
            }
            if (searchParameterModel.content.isEmpty()) {
                if (searchParameterModel.error != null) {
                    searchParameterModel.error?.let {
                        CenterColumnInfo {
                            Text(stringResource(Res.string.error_info).format(it.message))
                            Button({
                                ss.launch {
                                    searchParameterModel.reload()
                                }
                            }) {
                                Text(stringResource(Res.string.click_reload))
                            }
                        }
                    }
                } else if (!searchParameterModel.loading) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text(stringResource(Res.string.nothing))
                    }
                }
            }
        }
//        Box(Modifier.fillMaxSize().padding(pd), Alignment.TopCenter) {
//
//        }
    }
}

@Composable
fun SearchScreen(modifier: Modifier, searchParameterModel: SearchParameterModel) {
    val ss = rememberCoroutineScope()
    val mx = LocalWindowSize.current.width
    StandardSearchLikeWithUp(searchParameterModel, modifier) {
        SearchContent(
            Modifier,
            searchParameterModel,
            defaultStaggeredGridCell(LocalWindowSize.current.width),
            mx < SmallScreenDpLine && !ConfigUtil.forceGrid.value
                && searchParameterModel.configs.searchTarget.realValue == 0,
            ss = ss
        )
    }
}
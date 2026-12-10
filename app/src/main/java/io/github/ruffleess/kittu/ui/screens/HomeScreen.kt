package io.github.ruffleess.kittu.ui.screens

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.dp
import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.Routes
import io.github.ruffleess.kittu.ui.components.Thumbnail
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.ruffleess.kittu.innertube.HomePage
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.ui.Load
import io.github.ruffleess.kittu.ui.components.ErrorView
import io.github.ruffleess.kittu.ui.components.LoadingView
import io.github.ruffleess.kittu.ui.components.SectionView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class HomeViewModel : ViewModel() {
    private val _state = MutableStateFlow<Load<HomePage>>(Load.Loading)
    val state: StateFlow<Load<HomePage>> get() = _state
    val refreshing = MutableStateFlow(false)
    private var loadingMore = false

    init {
        load()
    }

    fun load(refresh: Boolean = false) {
        if (refresh) refreshing.value = true else _state.value = Load.Loading
        viewModelScope.launch {
            val result = runCatching { InnerTube.home() }
            if (!refresh || result.isSuccess) {
                _state.value = result.fold({ Load.Done(it) }, { Load.Failed(it) })
            }
            refreshing.value = false
        }
    }

    fun more() {
        val page = (_state.value as? Load.Done)?.value ?: return
        val token = page.continuation ?: return
        if (loadingMore) return
        loadingMore = true
        viewModelScope.launch {
            runCatching { InnerTube.home(token) }.onSuccess { next ->
                _state.value = Load.Done(HomePage(page.sections + next.sections, next.continuation))
            }
            loadingMore = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(padding: PaddingValues, model: HomeViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val refreshing by model.refreshing.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val list = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = list.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 2
        }
    }
    LaunchedEffect(nearEnd, state) { if (nearEnd) model.more() }

    val nav = LocalNavController.current
    val account by AccountStore.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Home") },
                actions = {
                    IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) {
                        val avatar = account.account?.avatar
                        if (avatar != null) Thumbnail(avatar, Modifier.size(32.dp), CircleShape, 96)
                        else Icon(Icons.Rounded.Settings, "Settings")
                    }
                },
                scrollBehavior = scroll,
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { model.load(refresh = true) },
            modifier = Modifier.fillMaxSize().padding(inner),
        ) {
            when (val s = state) {
                Load.Loading -> LoadingView()
                is Load.Failed -> ErrorView(s.error, { model.load() })
                is Load.Done -> LazyColumn(state = list, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(s.value.sections, key = { i, section -> "$i:${section.title}" }) { _, section ->
                        SectionView(section)
                    }
                }
            }
        }
    }
}

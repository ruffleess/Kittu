package io.github.ruffleess.kittu.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.ruffleess.kittu.innertube.Artist
import io.github.ruffleess.kittu.innertube.InnerTube
import io.github.ruffleess.kittu.innertube.Item
import io.github.ruffleess.kittu.innertube.ItemsPage
import io.github.ruffleess.kittu.innertube.SearchFilter
import io.github.ruffleess.kittu.innertube.SearchSummary
import io.github.ruffleess.kittu.ui.Load
import io.github.ruffleess.kittu.ui.LocalNavController
import io.github.ruffleess.kittu.ui.LocalPlayer
import io.github.ruffleess.kittu.ui.LocalSearchFocus
import io.github.ruffleess.kittu.ui.components.ErrorView
import io.github.ruffleess.kittu.ui.components.ItemRow
import io.github.ruffleess.kittu.ui.components.LoadingView
import io.github.ruffleess.kittu.ui.components.Thumbnail
import io.github.ruffleess.kittu.ui.components.subtitle
import io.github.ruffleess.kittu.ui.open
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class SearchViewModel : ViewModel() {
    val query = MutableStateFlow("")
    val submitted = MutableStateFlow("")
    val editing = MutableStateFlow(true)
    val suggestions = MutableStateFlow<List<String>>(emptyList())
    val filter = MutableStateFlow(SearchFilter.All)
    val summary = MutableStateFlow<Load<SearchSummary>?>(null)
    val filtered = MutableStateFlow<Load<ItemsPage>?>(null)
    private var suggestJob: Job? = null
    private var searchJob: Job? = null
    private var loadingMore = false

    fun onQuery(value: String) {
        query.value = value
        editing.value = true
        suggestJob?.cancel()
        if (value.isBlank()) {
            suggestions.value = emptyList()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(200)
            runCatching { InnerTube.suggestions(value) }.onSuccess { suggestions.value = it }
        }
    }

    fun submit(value: String = query.value) {
        if (value.isBlank()) return
        query.value = value
        submitted.value = value
        editing.value = false
        run()
    }

    fun setFilter(value: SearchFilter) {
        filter.value = value
        if (submitted.value.isNotBlank()) run()
    }

    fun run() {
        val q = submitted.value
        val f = filter.value
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (f == SearchFilter.All) {
                summary.value = Load.Loading
                summary.value = runCatching { InnerTube.search(q) }.fold({ Load.Done(it) }, { Load.Failed(it) })
            } else {
                filtered.value = Load.Loading
                filtered.value = runCatching { InnerTube.search(q, f) }.fold({ Load.Done(it) }, { Load.Failed(it) })
            }
        }
    }

    fun more() {
        val page = (filtered.value as? Load.Done)?.value ?: return
        val token = page.continuation ?: return
        if (loadingMore || filter.value == SearchFilter.All) return
        loadingMore = true
        viewModelScope.launch {
            runCatching { InnerTube.search(submitted.value, filter.value, token) }.onSuccess { next ->
                filtered.value = Load.Done(ItemsPage((page.items + next.items).distinctBy { it.id }, next.continuation))
            }
            loadingMore = false
        }
    }
}

@Composable
fun SearchScreen(padding: PaddingValues, model: SearchViewModel = viewModel()) {
    val query by model.query.collectAsStateWithLifecycle()
    val editing by model.editing.collectAsStateWithLifecycle()
    val suggestions by model.suggestions.collectAsStateWithLifecycle()
    val filter by model.filter.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val focusTrigger = LocalSearchFocus.current
    LaunchedEffect(focusTrigger) { if (focusTrigger > 0 && model.submitted.value.isEmpty()) focus.requestFocus() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TextField(
            value = query,
            onValueChange = model::onQuery,
            placeholder = { Text("Songs, albums, artists") },
            singleLine = true,
            shape = CircleShape,
            leadingIcon = {
                if (editing && model.submitted.value.isNotEmpty()) {
                    IconButton(onClick = { model.editing.value = false; focusManager.clearFocus() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                } else Icon(Icons.Rounded.Search, null)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { model.onQuery(""); focus.requestFocus() }) { Icon(Icons.Rounded.Close, "Clear") }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { model.submit(); focusManager.clearFocus() }),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focus)
                .onFocusChanged { if (it.isFocused) model.editing.value = true },
        )

        if (editing) {
            LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
                items(suggestions) { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { model.submit(suggestion); focusManager.clearFocus() }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(16.dp))
                        Text(suggestion, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { model.onQuery(suggestion) }) {
                            Icon(Icons.Rounded.NorthWest, "Use", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            return@Column
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(SearchFilter.entries) { entry ->
                FilterChip(selected = entry == filter, onClick = { model.setFilter(entry) }, label = { Text(entry.name) })
            }
        }

        if (filter == SearchFilter.All) SummaryResults(model, padding) else FilteredResults(model, padding)
    }
}

@Composable
private fun SummaryResults(model: SearchViewModel, padding: PaddingValues) {
    val state by model.summary.collectAsStateWithLifecycle()
    val nav = LocalNavController.current
    val player = LocalPlayer.current
    when (val s = state) {
        null, Load.Loading -> LoadingView()
        is Load.Failed -> ErrorView(s.error, model::run)
        is Load.Done -> LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            s.value.top?.let { top ->
                item(key = "top") { TopResult(top) { nav.open(top, player) } }
            }
            items(s.value.items, key = { it.id }) { item -> ResultRow(item) }
        }
    }
}

@Composable
private fun FilteredResults(model: SearchViewModel, padding: PaddingValues) {
    val state by model.filtered.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = list.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, state) { if (nearEnd) model.more() }
    when (val s = state) {
        null, Load.Loading -> LoadingView()
        is Load.Failed -> ErrorView(s.error, model::run)
        is Load.Done -> LazyColumn(state = list, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            items(s.value.items, key = { it.id }) { item -> ResultRow(item) }
            if (s.value.continuation != null) {
                item(key = "more") {
                    CircularProgressIndicator(Modifier.padding(24.dp).size(32.dp))
                }
            }
        }
    }
}

@Composable
private fun ResultRow(item: Item) {
    val nav = LocalNavController.current
    val player = LocalPlayer.current
    ItemRow(item, { nav.open(item, player) })
}

@Composable
private fun TopResult(item: Item, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(
                item.thumbnail,
                Modifier.size(88.dp),
                if (item is Artist) CircleShape else RoundedCornerShape(12.dp),
                240,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.subtitle(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

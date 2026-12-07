package com.example.mypersiandictyak.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val results: List<DictionaryWord> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: Boolean = false,
)

@OptIn(FlowPreview::class)
class SearchViewModel : ViewModel() {

    private val repository = DictionaryRepository()

    private val queryFlow = MutableStateFlow("")
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var page = 0
    private val seenKeys = HashSet<String>()
    private var searchJob: Job? = null

    init {
        queryFlow
            .debounce(350)
            .distinctUntilChanged()
            .onEach { startSearch(it) }
            .launchIn(viewModelScope)
    }

    fun onQueryChange(query: String) {
        _state.value = _state.value.copy(query = query)
        queryFlow.value = query.trim()
    }

    fun clear() = onQueryChange("")

    fun retry() = startSearch(queryFlow.value)

    private fun startSearch(query: String) {
        searchJob?.cancel()
        page = 0
        seenKeys.clear()
        if (query.length < MIN_QUERY) {
            _state.value = _state.value.copy(results = emptyList(), loading = false, endReached = true, error = false)
            return
        }
        _state.value = _state.value.copy(loading = true, error = false, results = emptyList(), endReached = false)
        searchJob = viewModelScope.launch { loadPage(query, replace = true) }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || s.endReached || s.results.isEmpty()) return
        _state.value = s.copy(loadingMore = true)
        searchJob = viewModelScope.launch { loadPage(queryFlow.value, replace = false) }
    }

    private suspend fun loadPage(query: String, replace: Boolean) {
        try {
            val raw = repository.search(query, page)
            page++
            val fresh = raw.filter { seenKeys.add(DictionaryFormatter.dedupKey(it)) }
            val current = if (replace) emptyList() else _state.value.results
            _state.value = _state.value.copy(
                results = current + fresh,
                loading = false,
                loadingMore = false,
                endReached = raw.size < DictionaryRepository.PAGE_SIZE,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = _state.value.copy(loading = false, loadingMore = false, error = replace)
        }
    }

    companion object {
        const val MIN_QUERY = 2
    }
}

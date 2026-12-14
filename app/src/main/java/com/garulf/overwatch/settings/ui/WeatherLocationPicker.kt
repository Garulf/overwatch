package com.garulf.overwatch.settings.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.displayLabel
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.garulf.overwatch.ui.modal.RegisterModal

private const val SEARCH_DEBOUNCE_MS = 400L
private const val MIN_QUERY_LENGTH = 2
private const val PLACEHOLDER = "Search for a city"
private const val SEARCHING = "Searching..."
private const val NO_PLACES = "No places found"
private const val UNREACHABLE = "Can't reach the weather service"

internal sealed interface PlaceSearchState {
    data object Idle : PlaceSearchState
    data object Searching : PlaceSearchState
    data class Found(val places: List<GeoLocation>) : PlaceSearchState
    data object Failed : PlaceSearchState
}

internal fun PlaceSearchState.leadsToResults(): Boolean =
    this == PlaceSearchState.Searching || (this is PlaceSearchState.Found && places.isNotEmpty())

internal suspend fun searchPlacesAfterDebounce(
    query: String,
    search: suspend (String) -> List<GeoLocation>,
    onState: (PlaceSearchState) -> Unit,
) {
    if (query.trim().length < MIN_QUERY_LENGTH) return onState(PlaceSearchState.Idle)
    onState(PlaceSearchState.Searching)
    delay(SEARCH_DEBOUNCE_MS)
    try {
        onState(PlaceSearchState.Found(search(query.trim())))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        onState(PlaceSearchState.Failed)
    }
}

@Composable
internal fun WeatherLocationPicker(
    search: suspend (String) -> List<GeoLocation>,
    onPick: (GeoLocation) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var state by remember { mutableStateOf<PlaceSearchState>(PlaceSearchState.Idle) }
    var focusFirstResult by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val firstResult = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onClose)
    RegisterModal()
    LaunchedEffect(Unit) {
        withFrameNanos {}
        fieldFocus.requestFocusIfAttached()
    }
    LaunchedEffect(query) { searchPlacesAfterDebounce(query, search) { state = it } }
    LaunchedEffect(focusFirstResult, state) {
        if (!focusFirstResult || state == PlaceSearchState.Searching) return@LaunchedEffect
        if (state.leadsToResults()) {
            withFrameNanos {}
            firstResult.requestFocusIfAttached()
        }
        focusFirstResult = false
    }
    val submit: () -> Unit = {
        if (state.leadsToResults()) {
            focusFirstResult = true
        } else {
            focusManager.moveFocus(FocusDirection.Down)
        }
    }

    val changeQuery: (String) -> Unit = {
        query = it
        focusFirstResult = false
    }
    PlaceField(query, changeQuery, submit, Modifier.focusRequester(fieldFocus))
    when (val current = state) {
        PlaceSearchState.Idle -> Unit
        PlaceSearchState.Searching -> InfoRow(SEARCHING)
        PlaceSearchState.Failed -> InfoRow(UNREACHABLE)
        is PlaceSearchState.Found ->
            if (current.places.isEmpty()) {
                InfoRow(NO_PLACES)
            } else {
                current.places.forEachIndexed { index, place ->
                    SettingRow(
                        title = place.displayLabel(),
                        onClick = { onPick(place) },
                        modifier = if (index == 0) Modifier.focusRequester(firstResult) else Modifier,
                    )
                }
            }
    }
}

@Composable
private fun PlaceField(query: String, onQueryChange: (String) -> Unit, onSubmit: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        keyboard?.hide()
        onSubmit()
    }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = fieldTextStyle(focused),
        cursorBrush = fieldCursor(focused),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }, onDone = { submit() }),
        modifier = modifier
            .settingsFieldSpacing()
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                val isKeyDown = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionCenter -> true.also { if (isKeyDown) keyboard?.show() }
                    Key.DirectionDown -> true.also { if (isKeyDown) submit() }
                    else -> false
                }
            }
            .settingsFieldFill(focused),
        decorationBox = { inner -> FieldDecoration(PLACEHOLDER, empty = query.isEmpty(), inner = inner) },
    )
}

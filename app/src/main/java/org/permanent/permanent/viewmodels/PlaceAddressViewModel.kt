package org.permanent.permanent.viewmodels

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.google.android.libraries.places.api.net.PlacesClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.permanent.permanent.PermanentApplication
import org.permanent.permanent.R
import org.permanent.permanent.models.PlaceAddress
import org.permanent.permanent.network.ConnectivityMonitorImpl
import org.permanent.permanent.network.IConnectivityMonitor
import org.permanent.permanent.network.IResponseListener
import org.permanent.permanent.network.models.FileData
import org.permanent.permanent.repositories.FileRepositoryImpl
import org.permanent.permanent.repositories.IFileRepository

class PlaceAddressViewModel(application: Application) : ObservableAndroidViewModel(application) {

    enum class Screen { SEARCH, FORM, COUNTRY }

    // How the form was filled: from a search match, typed by the member, or opened on a saved place.
    enum class Form { SELECTED, CUSTOM, EDIT }

    enum class Field { NAME, ADDRESS, CITY, STATE, POSTAL_CODE }

    enum class Option { APPROXIMATE, UNCERTAIN, UNKNOWN }

    enum class Message { DISCARD_CHANGES, FAILED, NO_INTERNET }

    class Match(val id: String, val name: String, val address: String)

    sealed interface Matches {
        data object None : Matches
        data object Loading : Matches
        data object Empty : Matches
        class Found(val list: List<Match>) : Matches
    }

    private var fileRepository: IFileRepository = FileRepositoryImpl(application)
    private val placesClient: PlacesClient = Places.createClient(application)
    private val connectivityMonitor: IConnectivityMonitor =
        (application as? PermanentApplication)?.connectivityMonitor ?: ConnectivityMonitorImpl(application)
    // One token ties the typed searches to the fetch that ends them, as Google bills them together.
    private var token = AutocompleteSessionToken.newInstance()
    private var fileData: FileData? = null
    private var saved = PlaceAddress()
    private var searchJob: Job? = null
    private var searchRound = 0
    private var pickRound = 0

    var screens by mutableStateOf(listOf(Screen.SEARCH))
        private set
    var form by mutableStateOf(Form.EDIT)
        private set
    var place by mutableStateOf(PlaceAddress())
        private set
    var searchText by mutableStateOf("")
        private set
    private var matches by mutableStateOf<Matches>(Matches.None)
    private var isPicking by mutableStateOf(false)
    var isSaving by mutableStateOf(false)
        private set
    var message by mutableStateOf<Message?>(null)
    val onSaved = SingleLiveEvent<String?>()

    fun start(fileData: FileData) {
        if (this.fileData != null) return
        this.fileData = fileData
        saved = fileData.place ?: PlaceAddress()
        place = saved
        screens = listOf(if (saved.isEmpty) Screen.SEARCH else Screen.FORM)
    }

    val screen: Screen get() = screens.last()

    val showsBack: Boolean get() = screens.size > 1

    // The loading row stands in for the matches while a tapped match is read.
    val shownMatches: Matches get() = if (isPicking) Matches.Loading else matches

    val titleRes: Int
        get() = when (screen) {
            Screen.SEARCH -> R.string.place_add_title
            Screen.COUNTRY -> R.string.place_country
            Screen.FORM -> when (form) {
                Form.SELECTED -> R.string.place_add_title
                Form.CUSTOM -> R.string.place_custom_title
                Form.EDIT -> R.string.place_edit_title
            }
        }

    val showsNameChip: Boolean get() = form == Form.SELECTED && place.name.isNotEmpty()

    // The form of a saved place has no search behind it. An unknown place has nothing to search.
    val showsSearchRow: Boolean get() = screens.first() == Screen.FORM && !place.isUnknown

    val showsClear: Boolean get() = !place.isEmpty

    private val isChanged: Boolean get() = place.toSave != saved.toSave

    val canSave: Boolean get() = isChanged && !(saved.isEmpty && place.isEmpty) && !isSaving

    // Unknown switches the other two off; their values come back when it is switched off.
    fun isOn(option: Option): Boolean = when (option) {
        Option.APPROXIMATE -> place.isApproximate && !place.isUnknown
        Option.UNCERTAIN -> place.isUncertain && !place.isUnknown
        Option.UNKNOWN -> place.isUnknown
    }

    fun isEnabled(option: Option): Boolean = !isSaving && (option == Option.UNKNOWN || !place.isUnknown)

    fun onOptionChanged(option: Option, on: Boolean) {
        if (!isEnabled(option)) return
        place = when (option) {
            Option.APPROXIMATE -> place.copy(isApproximate = on)
            Option.UNCERTAIN -> place.copy(isUncertain = on)
            Option.UNKNOWN -> place.copy(isUnknown = on)
        }
    }

    fun text(field: Field): String = when (field) {
        Field.NAME -> place.name
        Field.ADDRESS -> place.address
        Field.CITY -> place.city
        Field.STATE -> place.state
        Field.POSTAL_CODE -> place.postalCode
    }

    fun onSearchTextChanged(text: String) {
        if (text == searchText) return
        searchText = text
        dropPick()
        searchJob?.cancel()
        val round = ++searchRound
        val query = text.trim()
        if (query.isEmpty()) {
            matches = Matches.None
            return
        }
        matches = Matches.Loading
        searchJob = viewModelScope.launch {
            delay(TYPING_PAUSE_MS)
            find(query, round)
        }
    }

    private fun find(query: String, round: Int) {
        if (!connectivityMonitor.isConnected) {
            showNoInternet()
            return
        }
        val request = FindAutocompletePredictionsRequest.builder()
            .setSessionToken(token)
            .setQuery(query)
            .build()
        placesClient.findAutocompletePredictions(request)
            .addOnSuccessListener { response ->
                // An answer to text the member has typed over is dropped.
                if (round != searchRound) return@addOnSuccessListener
                val found = response.autocompletePredictions.map {
                    Match(it.placeId, it.getPrimaryText(null).toString(), it.getSecondaryText(null).toString())
                }
                matches = if (found.isEmpty()) Matches.Empty else Matches.Found(found)
            }
            .addOnFailureListener {
                if (round != searchRound) return@addOnFailureListener
                if (connectivityMonitor.isConnected) {
                    matches = Matches.None
                    // A member who left the search for the form gets no alert about it.
                    if (screen == Screen.SEARCH) message = Message.FAILED
                } else {
                    showNoInternet()
                }
            }
    }

    private fun showNoInternet() {
        matches = Matches.None
        message = Message.NO_INTERNET
    }

    // When the address cannot be read, the form opens with the name alone.
    fun onMatchClick(match: Match) {
        if (isPicking) return
        if (!connectivityMonitor.isConnected) {
            message = Message.NO_INTERNET
            return
        }
        isPicking = true
        val round = pickRound
        val request = FetchPlaceRequest
            .builder(match.id, listOf(Place.Field.NAME, Place.Field.ADDRESS_COMPONENTS))
            .setSessionToken(token)
            .build()
        placesClient.fetchPlace(request)
            .addOnSuccessListener { response ->
                token = AutocompleteSessionToken.newInstance()
                val parts = response.place.addressComponents?.asList().orEmpty()
                    .map { PlaceAddress.Part(it.types, it.name, it.shortName) }
                onPicked(PlaceAddress.from(response.place.name ?: match.name, parts), round)
            }
            .addOnFailureListener {
                token = AutocompleteSessionToken.newInstance()
                onPicked(PlaceAddress(name = match.name), round)
            }
    }

    private fun onPicked(picked: PlaceAddress, round: Int) {
        if (round != pickRound) return
        isPicking = false
        place = picked
        form = Form.SELECTED
        showForm()
    }

    private fun dropPick() {
        pickRound++
        isPicking = false
    }

    fun onAddCustomClick() {
        dropPick()
        place = PlaceAddress()
        form = Form.CUSTOM
        showForm()
    }

    private fun showForm() {
        screens = if (screens.first() == Screen.FORM) listOf(Screen.FORM) else listOf(Screen.SEARCH, Screen.FORM)
    }

    // A typed change makes the place a custom one.
    fun onFieldChanged(field: Field, text: String) {
        if (isSaving || text == text(field)) return
        place = when (field) {
            Field.NAME -> place.copy(name = text)
            Field.ADDRESS -> place.copy(address = text)
            Field.CITY -> place.copy(city = text)
            Field.STATE -> place.copy(state = text)
            Field.POSTAL_CODE -> place.copy(postalCode = text)
        }
        form = Form.CUSTOM
    }

    fun onRemoveNameClick() {
        if (!isSaving) place = place.copy(name = "")
    }

    fun onCountryRowClick() {
        if (!isSaving) screens = screens + Screen.COUNTRY
    }

    fun onCountryChosen(name: String) {
        if (name != place.country) {
            place = place.copy(country = name)
            form = Form.CUSTOM
        }
        onBack()
    }

    fun onSearchRowClick() {
        if (!isSaving) screens = screens + Screen.SEARCH
    }

    // False when there is no screen to go back to.
    fun onBack(): Boolean {
        if (screens.size <= 1) return false
        dropPick()
        screens = screens.dropLast(1)
        return true
    }

    // Save then clears the server; the coordinates are not touched.
    fun onClearClick() {
        if (!isSaving) place = PlaceAddress()
    }

    // True when the sheet can close now; otherwise it waits for a save or asks to confirm.
    fun onCloseRequest(): Boolean {
        if (isSaving) return false
        if (!isChanged) return true
        message = Message.DISCARD_CHANGES
        return false
    }

    fun onSaveClick() {
        val fileData = fileData ?: return
        if (!canSave) return
        if (!connectivityMonitor.isConnected) {
            message = Message.NO_INTERNET
            return
        }
        isSaving = true
        fileRepository.updateRecordPlace(fileData, place, object : IResponseListener {
            override fun onSuccess(message: String?) {
                isSaving = false
                onSaved.value = message
            }

            override fun onFailed(error: String?) {
                isSaving = false
                this@PlaceAddressViewModel.message = Message.FAILED
            }
        })
    }

    companion object {
        private const val TYPING_PAUSE_MS = 400L
    }
}

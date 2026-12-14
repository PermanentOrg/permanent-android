package org.permanent.permanent.ui.fileView.compose

import CustomDialog
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.permanent.permanent.R
import org.permanent.permanent.models.CountryCatalog
import org.permanent.permanent.ui.bulkEditMetadata.compose.SHEET_HEIGHT_FRACTION
import org.permanent.permanent.ui.bulkEditMetadata.compose.SheetCircleButton
import org.permanent.permanent.ui.bulkEditMetadata.compose.SheetShape
import org.permanent.permanent.ui.bulkEditMetadata.compose.mediumFont
import org.permanent.permanent.ui.bulkEditMetadata.compose.regularFont
import org.permanent.permanent.viewmodels.PlaceAddressViewModel
import org.permanent.permanent.viewmodels.PlaceAddressViewModel.Field
import org.permanent.permanent.viewmodels.PlaceAddressViewModel.Matches
import org.permanent.permanent.viewmodels.PlaceAddressViewModel.Message
import org.permanent.permanent.viewmodels.PlaceAddressViewModel.Option
import org.permanent.permanent.viewmodels.PlaceAddressViewModel.Screen

private val FieldShape = RoundedCornerShape(12.dp)
private val FadeHeight = 48.dp
private val bodyStyle = TextStyle(fontSize = 14.sp, lineHeight = 24.sp, fontFamily = regularFont)
private val bodyMediumStyle = bodyStyle.copy(fontFamily = mediumFont)
private val smallStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontFamily = regularFont)

@Composable
fun PlaceAddressScreen(viewModel: PlaceAddressViewModel, onCloseClick: () -> Unit, onDiscard: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(SHEET_HEIGHT_FRACTION)
            .clip(SheetShape)
            .background(Color.White)
            .navigationBarsPadding()
            .imePadding()
    ) {
        Header(viewModel, onCloseClick)
        when (viewModel.screen) {
            Screen.SEARCH -> SearchScreen(viewModel)
            Screen.FORM -> FormScreen(viewModel, onCloseClick)
            Screen.COUNTRY -> CountryScreen(viewModel)
        }
    }
    Messages(viewModel, onDiscard)
}

@Composable
private fun Header(viewModel: PlaceAddressViewModel, onCloseClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (viewModel.showsBack) {
            SheetCircleButton(
                R.drawable.ic_arrow_back_blue, stringResource(R.string.back), dark = false
            ) { viewModel.onBack() }
        } else {
            Spacer(modifier = Modifier.size(48.dp))
        }
        Text(
            text = stringResource(viewModel.titleRes),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            style = TextStyle(
                fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = (-0.16).sp,
                fontFamily = mediumFont, color = colorResource(R.color.blue900)
            )
        )
        if (viewModel.screen == Screen.COUNTRY) {
            Spacer(modifier = Modifier.size(48.dp))
        } else {
            SheetCircleButton(
                R.drawable.ic_close_light_blue, stringResource(R.string.button_cancel), dark = false, onClick = onCloseClick
            )
        }
    }
}

// region Search

@Composable
private fun SearchScreen(viewModel: PlaceAddressViewModel) {
    val blue900 = colorResource(R.color.blue900)
    val matches = viewModel.shownMatches
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        TextBox(
            iconRes = R.drawable.ic_search_middle_grey,
            prompt = stringResource(R.string.place_search_hint),
            text = viewModel.searchText,
            onTextChange = viewModel::onSearchTextChanged,
            large = true,
            startsFocused = true,
            imeAction = ImeAction.Search
        )
        if (matches != Matches.None) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (matches) {
                    is Matches.Found -> matches.list.forEach { match ->
                        ResultRow(R.drawable.ic_place_result, match.name, match.address) { viewModel.onMatchClick(match) }
                    }
                    Matches.Loading -> SkeletonRow()
                    else -> ResultRow(
                        R.drawable.ic_place_no_result,
                        stringResource(R.string.place_no_results_title),
                        stringResource(R.string.place_no_results_message)
                    )
                }
            }
            Separator()
        }
        ActionRow(
            iconRes = R.drawable.ic_place_name,
            title = stringResource(R.string.place_add_custom),
            color = blue900,
            style = bodyMediumStyle,
            opensScreen = true,
            onClick = viewModel::onAddCustomClick
        )
    }
}

// With no click it is a note, not a match: no arrow.
@Composable
private fun ResultRow(iconRes: Int, name: String, address: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = colorResource(R.color.blue200)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = name, style = bodyMediumStyle.copy(color = colorResource(R.color.blue900)))
            if (address.isNotEmpty()) {
                Text(text = address, style = smallStyle.copy(color = colorResource(R.color.blue400)))
            }
        }
        if (onClick != null) {
            Icon(
                painter = painterResource(R.drawable.ic_angle_right_grey),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(24.dp)
            )
        } else {
            Spacer(modifier = Modifier.width(24.dp))
        }
    }
}

@Composable
private fun SkeletonRow() {
    val bar = colorResource(R.color.blue50)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Icon(painter = painterResource(R.drawable.ic_place_result), contentDescription = null, tint = bar)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 4.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.5f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(bar)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(bar)
            )
        }
    }
}

// endregion

// region Form

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FormScreen(viewModel: PlaceAddressViewModel, onCancelClick: () -> Unit) {
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val error500 = colorResource(R.color.error500)
    val blue900 = colorResource(R.color.blue900)
    // One per line under the name, the country row last: a field in use brings the next line into view.
    val lines = remember { List(5) { BringIntoViewRequester() } }
    // Taller than a line, so the line stops above the fade.
    val lineArea = with(LocalDensity.current) { Rect(0f, 0f, 1f, (48.dp + FadeHeight).toPx()) }
    fun showLine(index: Int) {
        scope.launch {
            delay(400)
            lines[index].bringIntoView(lineArea)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
                    .padding(start = 24.dp, end = 24.dp, bottom = FadeHeight),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                if (viewModel.place.isUnknown) {
                    UnknownBox()
                } else {
                    PlaceFields(viewModel, lines, ::showLine)
                }
                OptionRow(viewModel, Option.APPROXIMATE, R.string.date_time_approximate)
                OptionRow(viewModel, Option.UNCERTAIN, R.string.date_time_uncertain)
                OptionRow(viewModel, Option.UNKNOWN, R.string.date_time_unknown)
                if (viewModel.showsClear || viewModel.showsSearchRow) {
                    Separator()
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (viewModel.showsClear) {
                            ActionRow(
                                iconRes = R.drawable.ic_place_clear,
                                title = stringResource(R.string.place_clear),
                                color = error500,
                                style = bodyStyle,
                                opensScreen = false,
                                onClick = viewModel::onClearClick
                            )
                        }
                        if (viewModel.showsSearchRow) {
                            ActionRow(
                                iconRes = R.drawable.ic_search_middle_grey,
                                title = stringResource(R.string.place_search_again),
                                color = blue900,
                                style = bodyMediumStyle,
                                opensScreen = true
                            ) {
                                focusManager.clearFocus()
                                viewModel.onSearchRowClick()
                            }
                        }
                    }
                }
            }
            // The form fades to white before it touches the buttons.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(FadeHeight)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0f), Color.White)))
            )
        }
        FormButtons(viewModel, onCancelClick)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaceFields(viewModel: PlaceAddressViewModel, lines: List<BringIntoViewRequester>, showLine: (Int) -> Unit) {
    val focusManager = LocalFocusManager.current
    CapsLabel(stringResource(R.string.place_name_label))
    if (viewModel.showsNameChip) {
        NameChip(viewModel.place.name, viewModel::onRemoveNameClick)
    } else {
        TextBox(
            iconRes = R.drawable.ic_place_name,
            prompt = stringResource(R.string.place_name_prompt),
            text = viewModel.place.name,
            onTextChange = { viewModel.onFieldChanged(Field.NAME, it) },
            large = true,
            enabled = !viewModel.isSaving,
            startsFocused = viewModel.place.isEmpty && !viewModel.showsSearchRow,
            onFocus = { showLine(0) }
        )
    }
    CapsLabel(stringResource(R.string.place_address_label))
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AddressField(viewModel, Field.ADDRESS, R.drawable.ic_place_street, R.string.place_street_prompt, lines[0]) { showLine(1) }
        AddressField(viewModel, Field.CITY, R.drawable.ic_place_city, R.string.place_city_prompt, lines[1]) { showLine(2) }
        AddressField(viewModel, Field.STATE, R.drawable.ic_place_state, R.string.place_state_prompt, lines[2]) { showLine(3) }
        AddressField(
            viewModel, Field.POSTAL_CODE, R.drawable.ic_place_postal_code, R.string.place_postal_code_prompt,
            lines[3], KeyboardCapitalization.Characters, ImeAction.Done
        ) { showLine(4) }
        CountryRow(viewModel.place.country, Modifier.bringIntoViewRequester(lines[4])) {
            focusManager.clearFocus()
            viewModel.onCountryRowClick()
        }
    }
}

// Stands in for the place and address fields of an unknown place.
@Composable
private fun UnknownBox() {
    Row(
        modifier = Modifier
            .padding(top = 8.dp)
            .largeBox(focused = false),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientIcon(R.drawable.ic_place_name)
        Text(
            text = stringResource(R.string.place_unknown_prompt),
            style = bodyStyle.copy(color = colorResource(R.color.blue200)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OptionRow(viewModel: PlaceAddressViewModel, option: Option, titleRes: Int) {
    val on = viewModel.isOn(option)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, enabled = viewModel.isEnabled(option), role = Role.Switch) {
                viewModel.onOptionChanged(option, it)
            },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(titleRes),
            modifier = Modifier.weight(1f),
            style = bodyStyle.copy(color = colorResource(R.color.blue900))
        )
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 20.dp)
                .clip(CircleShape)
                .background(colorResource(if (on) R.color.success500 else R.color.blue50))
                .padding(2.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun CapsLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = TextStyle(
            fontSize = 10.sp, lineHeight = 24.sp, letterSpacing = 1.6.sp,
            fontFamily = regularFont, color = colorResource(R.color.blue900)
        )
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AddressField(
    viewModel: PlaceAddressViewModel,
    field: Field,
    iconRes: Int,
    promptRes: Int,
    requester: BringIntoViewRequester,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Words,
    imeAction: ImeAction = ImeAction.Next,
    onFocus: () -> Unit
) {
    TextBox(
        iconRes = iconRes,
        prompt = stringResource(promptRes),
        text = viewModel.text(field),
        onTextChange = { viewModel.onFieldChanged(field, it) },
        modifier = Modifier.bringIntoViewRequester(requester),
        enabled = !viewModel.isSaving,
        capitalization = capitalization,
        imeAction = imeAction,
        onFocus = onFocus
    )
}

// The picked place's name on a pale ground, with an × that removes it.
@Composable
private fun NameChip(name: String, onRemoveClick: () -> Unit) {
    val blue900 = colorResource(R.color.blue900)
    Row(
        modifier = Modifier.largeBox(focused = true),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientIcon(R.drawable.ic_place_name)
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(4.dp))
                .background(colorResource(R.color.blue25))
                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                modifier = Modifier.weight(1f),
                style = bodyMediumStyle.copy(color = blue900),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                painter = painterResource(R.drawable.ic_close_light_blue),
                contentDescription = stringResource(R.string.place_remove_name),
                tint = blue900,
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onRemoveClick)
                    .padding(4.dp)
            )
        }
    }
}

@Composable
private fun CountryRow(country: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier.smallBox(focused = false, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientIcon(R.drawable.ic_place_country)
        Text(
            text = country.ifEmpty { stringResource(R.string.place_country) },
            modifier = Modifier.weight(1f),
            style = bodyStyle.copy(color = colorResource(if (country.isEmpty()) R.color.blue400 else R.color.blue900)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            painter = painterResource(R.drawable.ic_angle_right_grey),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun FormButtons(viewModel: PlaceAddressViewModel, onCancelClick: () -> Unit) {
    val focusManager = LocalFocusManager.current
    val blue900 = colorResource(R.color.blue900)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
                .clip(FieldShape)
                .background(colorResource(R.color.blue25))
                .clickable(enabled = !viewModel.isSaving, onClick = onCancelClick),
            contentAlignment = Alignment.Center
        ) {
            Text(text = stringResource(R.string.button_cancel), style = bodyMediumStyle.copy(color = blue900))
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
                .alpha(if (viewModel.canSave || viewModel.isSaving) 1f else 0.4f)
                .clip(FieldShape)
                .background(blue900)
                .clickable(enabled = viewModel.canSave) {
                    focusManager.clearFocus()
                    viewModel.onSaveClick()
                },
            contentAlignment = Alignment.Center
        ) {
            if (viewModel.isSaving) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            } else {
                Text(text = stringResource(R.string.save), style = bodyMediumStyle.copy(color = Color.White))
            }
        }
    }
}

// endregion

// region Country

@Composable
private fun CountryScreen(viewModel: PlaceAddressViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    val countries = remember(query) { CountryCatalog.search(query) }
    val chosen = viewModel.place.country
    val blue900 = colorResource(R.color.blue900)
    // Opens with the chosen country near the top, above the keyboard.
    val listState = rememberLazyListState(
        (CountryCatalog.all.indexOfFirst { it.name == chosen } - 2).coerceAtLeast(0)
    )
    LaunchedEffect(Unit) {
        snapshotFlow { query }.drop(1).collect { listState.scrollToItem(0) }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        TextBox(
            iconRes = R.drawable.ic_search_middle_grey,
            prompt = stringResource(R.string.country_search_hint),
            text = query,
            onTextChange = { query = it },
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
            large = true,
            startsFocused = true,
            imeAction = ImeAction.Search
        )
        if (countries.isEmpty()) {
            Text(
                text = stringResource(R.string.country_no_results),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp, vertical = 12.dp),
                style = bodyStyle.copy(color = colorResource(R.color.blue400))
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize(), state = listState) {
            items(countries, key = { it.code }) { country ->
                val selected = country.name == chosen
                Row(
                    modifier = Modifier
                        .padding(horizontal = 24.dp)
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colorResource(R.color.blue25) else Color.Transparent)
                        .clickable { viewModel.onCountryChosen(country.name) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = country.name,
                        modifier = Modifier.weight(1f),
                        style = bodyStyle.copy(color = blue900),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selected) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check_circle_green),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region Shared parts

@Composable
private fun Separator() = HorizontalDivider(thickness = 1.dp, color = colorResource(R.color.blue50))

@Composable
private fun GradientIcon(iconRes: Int) {
    val gradient = Brush.linearGradient(
        listOf(colorResource(R.color.barneyPurple), colorResource(R.color.colorAccent))
    )
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(colorResource(R.color.blue25)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithCache {
                    onDrawWithContent {
                        drawContent()
                        drawRect(gradient, blendMode = BlendMode.SrcIn)
                    }
                }
        )
    }
}

@Composable
private fun Modifier.largeBox(focused: Boolean): Modifier {
    val blue900 = colorResource(R.color.blue900)
    return this
        .fillMaxWidth()
        .then(
            if (focused) Modifier.shadow(16.dp, FieldShape, spotColor = blue900.copy(alpha = 0.16f), ambientColor = Color.Transparent)
            else Modifier
        )
        .clip(FieldShape)
        .background(Color.White)
        .border(1.dp, colorResource(if (focused) R.color.blue100 else R.color.blue50), FieldShape)
        .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
}

@Composable
private fun Modifier.smallBox(focused: Boolean, onClick: (() -> Unit)? = null): Modifier = this
    .fillMaxWidth()
    .height(48.dp)
    .clip(FieldShape)
    .border(1.dp, colorResource(if (focused) R.color.blue100 else R.color.blue50), FieldShape)
    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    .padding(start = 8.dp, end = 12.dp)

// A text field in a box with its icon. The large one is the search and the place name; it can be emptied with one tap.
@Composable
private fun TextBox(
    iconRes: Int,
    prompt: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    enabled: Boolean = true,
    startsFocused: Boolean = false,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Words,
    imeAction: ImeAction = ImeAction.Next,
    onFocus: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val blue900 = colorResource(R.color.blue900)
    var isFocused by remember { mutableStateOf(false) }
    val box = if (large) {
        Modifier.largeBox(isFocused)
    } else {
        Modifier.smallBox(isFocused)
    }
    Row(
        modifier = modifier
            .then(box)
            .clickable(enabled = enabled, indication = null, interactionSource = null) { focusRequester.requestFocus() },
        horizontalArrangement = Arrangement.spacedBy(if (large) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientIcon(iconRes)
        Box(modifier = Modifier.weight(1f)) {
            if (text.isEmpty()) {
                Text(
                    text = prompt,
                    style = bodyStyle.copy(color = colorResource(R.color.blue400)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                enabled = enabled,
                singleLine = true,
                textStyle = bodyStyle.copy(color = blue900),
                cursorBrush = SolidColor(blue900),
                keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = imeAction),
                keyboardActions = KeyboardActions(
                    onDone = { focusManager.clearFocus() },
                    onSearch = { focusManager.clearFocus() }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        if (it.isFocused && !isFocused) onFocus()
                        isFocused = it.isFocused
                    }
            )
        }
        if (large && text.isNotEmpty()) {
            Icon(
                painter = painterResource(R.drawable.ic_circle_xmark),
                contentDescription = stringResource(R.string.place_clear_text),
                tint = colorResource(R.color.blue200),
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { onTextChange("") }
            )
        }
    }
    if (startsFocused) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
}

// A row that does something: opens a screen (with the arrow) or clears the form.
@Composable
private fun ActionRow(
    iconRes: Int, title: String, color: Color, style: TextStyle, opensScreen: Boolean, onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(width = 48.dp, height = 24.dp), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = color,
                modifier = Modifier.wrapContentSize(unbounded = true)
            )
        }
        Text(text = title, modifier = Modifier.weight(1f), style = style.copy(color = color))
        if (opensScreen) {
            Icon(
                painter = painterResource(R.drawable.ic_angle_right_grey),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun Messages(viewModel: PlaceAddressViewModel, onDiscard: () -> Unit) {
    val dismiss = { viewModel.message = null }
    when (viewModel.message) {
        null -> Unit
        Message.DISCARD_CHANGES -> CustomDialog(
            title = stringResource(R.string.coordinates_discard_title),
            subtitle = stringResource(R.string.place_discard_message),
            okButtonText = stringResource(R.string.discard),
            cancelButtonText = stringResource(R.string.keep_editing),
            onConfirm = {
                dismiss()
                onDiscard()
            },
            onDismiss = dismiss
        )
        Message.NO_INTERNET ->
            OkAlert(stringResource(R.string.no_internet_title), stringResource(R.string.no_internet_message), onDismiss = dismiss)
        Message.FAILED ->
            OkAlert(stringResource(R.string.error_title), stringResource(R.string.generic_error_try_later), onDismiss = dismiss)
    }
}

@Composable
internal fun OkAlert(
    title: String, text: String, buttonText: String = stringResource(R.string.ok), onDismiss: () -> Unit
) {
    val blue900 = colorResource(R.color.blue900)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = buttonText, style = bodyMediumStyle.copy(color = blue900))
            }
        },
        title = { Text(text = title, style = bodyMediumStyle.copy(fontSize = 16.sp, color = blue900)) },
        text = { Text(text = text, style = bodyStyle.copy(color = blue900)) },
        containerColor = Color.White
    )
}

// endregion

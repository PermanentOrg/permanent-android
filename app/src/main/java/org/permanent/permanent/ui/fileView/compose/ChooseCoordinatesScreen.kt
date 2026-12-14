package org.permanent.permanent.ui.fileView.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import org.permanent.permanent.R
import org.permanent.permanent.models.Coordinates
import org.permanent.permanent.ui.bulkEditMetadata.compose.SHEET_HEIGHT_FRACTION
import org.permanent.permanent.ui.bulkEditMetadata.compose.SheetCircleButton
import org.permanent.permanent.ui.bulkEditMetadata.compose.SheetShape
import org.permanent.permanent.ui.bulkEditMetadata.compose.mediumFont
import org.permanent.permanent.ui.bulkEditMetadata.compose.regularFont
import CustomDialog
import org.permanent.permanent.viewmodels.ChooseCoordinatesViewModel

// The pin picture is 71x84 with its shadow; the tip is 52 down.
private val PinTip = Offset(0.5f, 52f / 84f)
private val HeaderHeight = 84.dp
private val MapSettings =
    MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false, myLocationButtonEnabled = false)

@Composable
fun ChooseCoordinatesScreen(viewModel: ChooseCoordinatesViewModel, onCloseClick: () -> Unit, onDiscard: () -> Unit) {
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(viewModel.startPlace.toLatLng(), viewModel.startZoom)
    }
    val markerState = remember { MarkerState() }
    val pin = viewModel.coordinates
    SideEffect { pin?.let { markerState.position = it.toLatLng() } }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(SHEET_HEIGHT_FRACTION)
            .clip(SheetShape)
            .background(colorResource(R.color.blue25))
    ) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            uiSettings = MapSettings,
            contentPadding = PaddingValues(top = HeaderHeight),
            onMapClick = { focusManager.clearFocus() },
            onMapLongClick = {
                if (!viewModel.isSaving) {
                    focusManager.clearFocus()
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.onMapLongPress(Coordinates(it.latitude, it.longitude))
                }
            }
        ) {
            val pinIcon = remember { BitmapDescriptorFactory.fromResource(R.drawable.ic_coordinates_pin) }
            if (pin != null) {
                Marker(
                    state = markerState,
                    icon = pinIcon,
                    anchor = PinTip,
                    onClick = { true }
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Header(onCloseClick)
            CoordinatesField(viewModel, modifier = Modifier.padding(horizontal = 24.dp))
        }

        SaveArea(
            viewModel,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(24.dp)
        )
    }

    if (viewModel.showDiscardDialog) {
        CustomDialog(
            title = stringResource(R.string.coordinates_discard_title),
            subtitle = stringResource(R.string.coordinates_discard_message),
            okButtonText = stringResource(R.string.discard),
            cancelButtonText = stringResource(R.string.keep_editing),
            onConfirm = {
                viewModel.showDiscardDialog = false
                onDiscard()
            },
            onDismiss = { viewModel.showDiscardDialog = false }
        )
    }

    LaunchedEffect(viewModel.typedPlace) {
        viewModel.typedPlace?.let {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(it.toLatLng(), ChooseCoordinatesViewModel.PLACE_ZOOM)
            )
        }
    }

    if (viewModel.showNotRecognized) {
        OkAlert(
            stringResource(R.string.coordinates_not_recognized_title),
            stringResource(R.string.coordinates_not_recognized_message),
            stringResource(R.string.edit_coordinates)
        ) { viewModel.showNotRecognized = false }
    }

    if (viewModel.showSaveFailed) {
        OkAlert(stringResource(R.string.error_title), stringResource(R.string.generic_error_try_later)) {
            viewModel.showSaveFailed = false
        }
    }
}

private fun Coordinates.toLatLng() = LatLng(latitude, longitude)

@Composable
private fun Header(onCloseClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HeaderHeight)
            .background(Brush.verticalGradient(0.1f to Color.White, 1f to Color.Transparent))
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Spacer(modifier = Modifier.size(48.dp))
        Box(modifier = Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.choose_coordinates),
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = (-0.16).sp,
                    fontFamily = mediumFont, color = colorResource(R.color.blue900)
                )
            )
        }
        SheetCircleButton(
            R.drawable.ic_close_light_blue, stringResource(R.string.button_cancel), dark = false, onClick = onCloseClick
        )
    }
}

@Composable
private fun CoordinatesField(viewModel: ChooseCoordinatesViewModel, modifier: Modifier = Modifier) {
    val focusManager = LocalFocusManager.current
    val blue900 = colorResource(R.color.blue900)
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val textStyle = TextStyle(fontSize = 14.sp, lineHeight = 24.sp, fontFamily = regularFont, color = blue900)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, shape, spotColor = blue900.copy(alpha = 0.12f), ambientColor = Color.Transparent)
            .clip(shape)
            .background(Color.White)
            .border(1.dp, colorResource(if (isFocused) R.color.blue100 else R.color.blue50), shape)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_coordinates_target),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(24.dp)
        )
        Box(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (viewModel.text.isEmpty()) {
                Text(
                    text = stringResource(R.string.file_info_add_coordinates),
                    style = textStyle.copy(color = blue900.copy(alpha = 0.64f))
                )
            }
            BasicTextField(
                value = viewModel.text,
                onValueChange = viewModel::onTextChanged,
                enabled = !viewModel.isSaving,
                singleLine = true,
                textStyle = textStyle,
                cursorBrush = SolidColor(blue900),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (viewModel.checkText()) focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused }
            )
        }
        if (viewModel.text.isNotEmpty()) {
            Icon(
                painter = painterResource(R.drawable.ic_circle_xmark),
                contentDescription = stringResource(R.string.clear_coordinates),
                tint = if (isFocused) blue900 else colorResource(R.color.blue200),
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = !viewModel.isSaving, onClick = viewModel::onClearClick)
            )
        }
    }
}

// Reads the typed text on its own, so typing does not redraw the map.
@Composable
private fun SaveArea(viewModel: ChooseCoordinatesViewModel, modifier: Modifier) {
    val focusManager = LocalFocusManager.current
    // The box is always there, so the keyboard height is known before Save shows.
    Box(modifier = modifier) {
        if (viewModel.showsSave) {
            SaveButton(
                isSaving = viewModel.isSaving,
                onClick = {
                    if (viewModel.checkText()) {
                        focusManager.clearFocus()
                        viewModel.onSaveClick()
                    }
                }
            )
        }
    }
}

@Composable
private fun SaveButton(isSaving: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colorResource(R.color.blue900))
            .clickable(enabled = !isSaving, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isSaving) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
        } else {
            Text(
                text = stringResource(R.string.save),
                style = TextStyle(fontSize = 14.sp, lineHeight = 24.sp, fontFamily = mediumFont, color = Color.White)
            )
        }
    }
}

package org.permanent.permanent.ui.fileView

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import org.permanent.permanent.R
import org.permanent.permanent.databinding.FragmentFileInfoBinding
import org.permanent.permanent.models.Coordinates
import org.permanent.permanent.models.PlaceAddress
import org.permanent.permanent.models.Tag
import org.permanent.permanent.network.models.FileData
import org.permanent.permanent.ui.PermanentBaseFragment
import org.permanent.permanent.ui.ComingSoonDialogFragment
import org.permanent.permanent.ui.bulkEditMetadata.EditDateTimeFragment
import org.permanent.permanent.ui.showKeyboardFor
import org.permanent.permanent.viewmodels.ChooseCoordinatesViewModel
import org.permanent.permanent.viewmodels.FileInfoViewModel

class FileInfoFragment : PermanentBaseFragment(), OnMapReadyCallback, GoogleMap.OnMapClickListener {

    private lateinit var viewModel: FileInfoViewModel
    private lateinit var binding: FragmentFileInfoBinding
    private var mapView: MapView? = null
    private var map: GoogleMap? = null
    private var marker: Marker? = null
    private var fileData: FileData? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        viewModel = ViewModelProvider(this)[FileInfoViewModel::class.java]
        binding = FragmentFileInfoBinding.inflate(inflater, container, false)
        binding.executePendingBindings()
        binding.lifecycleOwner = this
        binding.viewModel = viewModel
        mapView = binding.locationRow.mapView
        mapView?.clipToOutline = true
        mapView?.onCreate(savedInstanceState)
        map = null
        childFragmentManager.setFragmentResultListener(
            ChooseCoordinatesFragment.RESULT_KEY, viewLifecycleOwner
        ) { _, result ->
            viewModel.onCoordinatesSaved(
                result.getParcelable<Coordinates>(ChooseCoordinatesFragment.COORDINATES_KEY),
                result.getString(ChooseCoordinatesFragment.MESSAGE_KEY)
            )
            showPin()
        }
        childFragmentManager.setFragmentResultListener(
            PlaceAddressFragment.RESULT_KEY, viewLifecycleOwner
        ) { _, result ->
            viewModel.onPlaceSaved(
                result.getParcelable<PlaceAddress>(PlaceAddressFragment.PLACE_KEY),
                result.getString(PlaceAddressFragment.MESSAGE_KEY)
            )
        }
        arguments?.takeIf { it.containsKey(PARCELABLE_FILE_DATA_KEY) }?.apply {
            getParcelable<FileData>(PARCELABLE_FILE_DATA_KEY)?.also {
                fileData = it
                viewModel.setFileData(it)
                setUpTextRows()
                binding.dateRow.llBox.setOnClickListener { viewModel.onDateClick() }
                binding.locationRow.llBox.setOnClickListener { viewModel.onLocationClick() }
                binding.locationRow.llPlace.setOnClickListener { viewModel.onPlaceClick() }
                it.tags?.let { tags -> val mutableTags = tags.toMutableList()
                    mutableTags.sortBy { tag -> tag.name.lowercase() }
                    createChipsFor(mutableTags)
                }
                showPin()
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            if (insets.isVisible(WindowInsetsCompat.Type.ime())) view.post { scrollFocusedRowIntoView() }
            insets
        }
        return binding.root
    }

    private fun setUpTextRows() {
        binding.nameRow.etValue.doAfterTextChanged { text -> text?.let(viewModel::onNameTextChanged) }

        val description = binding.descriptionRow.etValue
        description.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        description.setRawInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        description.doAfterTextChanged { text -> text?.let(viewModel::onDescriptionTextChanged) }

        textRows.forEach { row ->
            row.etValue.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) row.root.post { scrollFocusedRowIntoView() } else viewModel.saveChanges()
            }
            row.etValue.setOnEditorActionListener { _, _, _ ->
                viewModel.saveChanges()
                false
            }
            row.llBox.setOnClickListener {
                if (viewModel.getIsEditable().value == true) row.etValue.focusAndShowKeyboard()
            }
        }
    }

    private val textRows get() = listOf(binding.nameRow, binding.descriptionRow)

    // The whole row being typed in, plus a row gap, stays above the keyboard
    private fun scrollFocusedRowIntoView() {
        val box = textRows.firstOrNull { it.etValue.hasFocus() }?.llBox ?: return
        val gap = resources.getDimensionPixelSize(R.dimen.info_row_gap_boxed)
        box.requestRectangleOnScreen(Rect(0, 0, box.width, box.height + gap), false)
    }

    private fun EditText.focusAndShowKeyboard() {
        requestFocus()
        setSelection(text.length)
        requireContext().showKeyboardFor(this)
    }

    private fun createChipsFor(tags: List<Tag>) {
        val chipGroup = binding.chipGroupFileTags
        for (tag in tags) {
            val chip = layoutInflater.inflate(
                R.layout.item_chip_action, chipGroup, false) as Chip
            chip.text = (tag.name)
            chip.setEnsureMinTouchTargetSize(false)
            chip.setOnClickListener { viewModel.onShowTagsEdit.call() }
            chipGroup.addView(chip)
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        map = googleMap
        marker = null
        googleMap.uiSettings.setAllGesturesEnabled(false)
        googleMap.uiSettings.isMapToolbarEnabled = false
        googleMap.setOnMapClickListener(this)
        googleMap.setOnMarkerClickListener {
            viewModel.onLocationClick()
            true
        }
        showPin()
    }

    private fun showPin() {
        val coordinates = fileData?.coordinates ?: return
        val googleMap = map ?: run {
            mapView?.getMapAsync(this)
            return
        }
        val latLng = LatLng(coordinates.latitude, coordinates.longitude)
        marker?.remove()
        marker = googleMap.addMarker(
            MarkerOptions().position(latLng)
                .icon(BitmapDescriptorFactory.fromResource(R.drawable.ic_coordinates_pin_small))
                .anchor(0.5f, 0.5f)
        )
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(latLng, ChooseCoordinatesViewModel.PLACE_ZOOM))
    }

    override fun onMapClick(latLng: LatLng) {
        viewModel.onLocationClick()
    }

    private val onShowDatePicker = Observer<Void?> {
        viewModel.saveChanges()
        if (ComingSoonDialogFragment.showForComplexDates(childFragmentManager, requireContext(), listOf(viewModel.savedDate()))) return@Observer
        val dateFragment = EditDateTimeFragment()
        dateFragment.setPickOnlyArguments(viewModel.savedDate(), viewModel.savesZone())
        dateFragment.show(childFragmentManager, dateFragment.tag)
        dateFragment.getOnDateChanged().observe(dateFragment) { viewModel.onDatePicked(it) }
    }

    private val onShowCoordinates = Observer<Void?> {
        viewModel.saveChanges()
        fileData?.let { ChooseCoordinatesFragment.newInstance(it).show(childFragmentManager, null) }
    }

    private val onShowPlace = Observer<Void?> {
        viewModel.saveChanges()
        fileData?.let { PlaceAddressFragment.newInstance(it).show(childFragmentManager, null) }
    }

    private val onFileInfoUpdated = Observer<String> { fileName ->
        (activity as AppCompatActivity?)?.supportActionBar?.title = fileName
        val resultIntent = Intent()
        resultIntent.putExtra(ACTIVITY_RESULT_FILE_NAME_KEY, fileName)
        activity?.setResult(Activity.RESULT_OK, resultIntent)
    }

    private val onShowTagsEdit = Observer<Void?> {
        val bundle = bundleOf(PARCELABLE_FILE_DATA_KEY to fileData)
        findNavController()
            .navigate(R.id.action_fileMetadataFragment_to_tagsEditFragment, bundle)
    }

    private val onShowMessage = Observer<String> { message ->
        val snackBar = Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
        val view: View = snackBar.view
        context?.let { view.setBackgroundColor(ContextCompat.getColor(it, R.color.deepGreen))
            snackBar.setTextColor(ContextCompat.getColor(it, R.color.paleGreen))
        }
        val snackbarTextTextView = view.findViewById(R.id.snackbar_text) as TextView
        snackbarTextTextView.setTypeface(snackbarTextTextView.typeface, Typeface.BOLD)
        snackBar.show()
    }

    private val onShowError = Observer<String> { message ->
        val snackBar = Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
        val view: View = snackBar.view
        context?.let { view.setBackgroundColor(ContextCompat.getColor(it, R.color.deepRed))
            snackBar.setTextColor(ContextCompat.getColor(it, R.color.white))
        }
        snackBar.show()
    }

    override fun connectViewModelEvents() {
        viewModel.getShowDatePicker().observe(this, onShowDatePicker)
        viewModel.onShowCoordinatesRequest.observe(this, onShowCoordinates)
        viewModel.onShowPlaceRequest.observe(this, onShowPlace)
        viewModel.getOnFileInfoUpdated().observe(this, onFileInfoUpdated)
        viewModel.getShowTagsEdit().observe(this, onShowTagsEdit)
        viewModel.getShowMessage().observe(this, onShowMessage)
        viewModel.getShowError().observe(this, onShowError)
    }

    override fun disconnectViewModelEvents() {
        viewModel.getShowDatePicker().removeObserver(onShowDatePicker)
        viewModel.onShowCoordinatesRequest.removeObserver(onShowCoordinates)
        viewModel.onShowPlaceRequest.removeObserver(onShowPlace)
        viewModel.getOnFileInfoUpdated().removeObserver(onFileInfoUpdated)
        viewModel.getShowTagsEdit().removeObserver(onShowTagsEdit)
        viewModel.getShowMessage().removeObserver(onShowMessage)
        viewModel.getShowError().removeObserver(onShowError)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView?.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        mapView?.onStart()
    }

    override fun onStop() {
        super.onStop()
        mapView?.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        mapView?.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        mapView?.onLowMemory()
    }

    override fun onResume() {
        super.onResume()
        connectViewModelEvents()
        mapView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        disconnectViewModelEvents()
        mapView?.onPause()
    }

    companion object {
        const val ACTIVITY_RESULT_FILE_NAME_KEY = "activity_result_file_name_key"
        const val ACTIVITY_RESULT_REQUEST_CODE = 1616
    }
}
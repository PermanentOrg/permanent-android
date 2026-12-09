package org.permanent.permanent.ui.fileView

import android.app.Dialog
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.addCallback
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.ComposeView
import androidx.core.os.bundleOf
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.permanent.permanent.network.models.FileData
import org.permanent.permanent.ui.PermanentBottomSheetFragment
import org.permanent.permanent.ui.fileView.compose.ChooseCoordinatesScreen
import org.permanent.permanent.viewmodels.ChooseCoordinatesViewModel

class ChooseCoordinatesFragment : PermanentBottomSheetFragment() {

    private lateinit var viewModel: ChooseCoordinatesViewModel

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        viewModel = ViewModelProvider(this)[ChooseCoordinatesViewModel::class.java]
        arguments?.getParcelable<FileData>(PARCELABLE_FILE_DATA_KEY)?.let {
            viewModel.start(it, savedInstanceState?.getString(TYPED_TEXT_KEY))
        }
        return ComposeView(requireContext()).apply {
            setContent {
                MaterialTheme {
                    ChooseCoordinatesScreen(viewModel, onCloseClick = ::close, onDiscard = ::dismiss)
                }
            }
        }
    }

    // The map needs the drag, and no way out may skip the unsaved-changes question.
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val sheetDialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        sheetDialog.behavior.isDraggable = false
        sheetDialog.onBackPressedDispatcher.addCallback(this) { close() }
        sheetDialog.setOnShowListener {
            val sheet =
                sheetDialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundColor(Color.TRANSPARENT)
            sheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            sheetDialog.findViewById<View>(com.google.android.material.R.id.touch_outside)
                ?.setOnClickListener { close() }
        }
        return sheetDialog
    }

    private fun close() {
        if (viewModel.onCloseRequest()) dismiss()
    }

    private val onSaved = Observer<String?> { message ->
        val saved = viewModel.coordinates
        setFragmentResult(
            RESULT_KEY,
            bundleOf(
                HAS_COORDINATES_KEY to (saved != null),
                LATITUDE_KEY to saved?.latitude,
                LONGITUDE_KEY to saved?.longitude,
                MESSAGE_KEY to message
            )
        )
        dismiss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(TYPED_TEXT_KEY, viewModel.text)
    }

    override fun connectViewModelEvents() {
        viewModel.onSaved.observe(this, onSaved)
    }

    override fun disconnectViewModelEvents() {
        viewModel.onSaved.removeObserver(onSaved)
    }

    override fun onResume() {
        super.onResume()
        connectViewModelEvents()
    }

    override fun onPause() {
        super.onPause()
        disconnectViewModelEvents()
    }

    companion object {
        const val RESULT_KEY = "choose_coordinates_result"
        const val HAS_COORDINATES_KEY = "has_coordinates_key"
        const val LATITUDE_KEY = "latitude_key"
        const val LONGITUDE_KEY = "longitude_key"
        const val MESSAGE_KEY = "message_key"
        private const val TYPED_TEXT_KEY = "typed_text_key"

        fun newInstance(fileData: FileData) = ChooseCoordinatesFragment().apply {
            arguments = bundleOf(PARCELABLE_FILE_DATA_KEY to fileData)
        }
    }
}

package org.permanent.permanent.ui.bulkEditMetadata

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.ComposeView
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.permanent.permanent.models.DatedValue
import org.permanent.permanent.models.DisplayDated
import org.permanent.permanent.models.EditedDate
import org.permanent.permanent.models.Record
import org.permanent.permanent.ui.ComingSoonDialogFragment
import org.permanent.permanent.ui.PermanentBottomSheetFragment
import org.permanent.permanent.ui.bulkEditMetadata.compose.EditDateTimeScreen
import org.permanent.permanent.ui.myFiles.PARCELABLE_FILES_KEY
import org.permanent.permanent.viewmodels.EditDateTimeViewModel

class EditDateTimeFragment : PermanentBottomSheetFragment() {
    private lateinit var viewModel: EditDateTimeViewModel
    private val onDateChanged = MutableLiveData<EditedDate>()


    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        viewModel = ViewModelProvider(this)[EditDateTimeViewModel::class.java]

        arguments?.getParcelableArrayList<Record>(PARCELABLE_FILES_KEY)?.let {
            viewModel.setRecords(it)
        }
        if (arguments?.containsKey(DISPLAY_TIME_KEY) == true) {
            viewModel.setPickOnly(
                DatedValue(
                    arguments?.getString(LEGACY_DATE_KEY),
                    arguments?.getString(DISPLAY_TIME_KEY),
                    arguments?.getString(TIMEZONE_KEY)
                ),
                arguments?.getBoolean(SAVES_ZONE_KEY) == true
            )
        }

        return ComposeView(requireContext()).apply {
            setContent {
                MaterialTheme {
                    EditDateTimeScreen(viewModel = viewModel, cancel = {
                        this@EditDateTimeFragment.dismiss()
                    })
                }
            }
        }
    }

    fun setBundleArguments(records: ArrayList<Record>) {
        val bundle = Bundle()
        bundle.putParcelableArrayList(PARCELABLE_FILES_KEY, records)
        this.arguments = bundle
    }

    // The item's raw values, not its shown date: the sheet decodes the EDTF string itself.
    fun setPickOnlyArguments(dated: DisplayDated, savesZone: Boolean) {
        arguments = bundleOf(
            DISPLAY_TIME_KEY to dated.displayTime,
            LEGACY_DATE_KEY to dated.displayDate,
            TIMEZONE_KEY to dated.timezone,
            SAVES_ZONE_KEY to savesZone
        )
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val bottomSheetDialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        bottomSheetDialog.setOnShowListener { dialog: DialogInterface ->
            val sheetDialog = dialog as BottomSheetDialog
            val bottomSheet =
                sheetDialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.setBackgroundColor(Color.TRANSPARENT)
            BottomSheetBehavior.from(bottomSheet as FrameLayout)
                .setState(BottomSheetBehavior.STATE_EXPANDED)
        }
        return bottomSheetDialog
    }

    private val onDateChangedObserver = Observer<EditedDate> {
        onDateChanged.value = it
    }

    override fun connectViewModelEvents() {
        viewModel.getOnDateChanged().observe(this, onDateChangedObserver)
    }

    override fun disconnectViewModelEvents() {
        viewModel.getOnDateChanged().removeObserver(onDateChangedObserver)
    }

    override fun onResume() {
        super.onResume()
        connectViewModelEvents()
    }

    override fun onPause() {
        super.onPause()
        disconnectViewModelEvents()
    }

    fun getOnDateChanged() = onDateChanged

    companion object {
        // The list menus' door: the complex-date message when an item's date can't be edited
        // in the app, else the sheet. The observer lives on the sheet, which outlives the menu.
        fun showFor(
            fragmentManager: FragmentManager, context: Context, records: ArrayList<Record>, onSaved: () -> Unit
        ) {
            if (ComingSoonDialogFragment.showForComplexDates(fragmentManager, context, records)) return
            val dateFragment = EditDateTimeFragment()
            dateFragment.setBundleArguments(records)
            dateFragment.show(fragmentManager, dateFragment.tag)
            dateFragment.getOnDateChanged().observe(dateFragment) { onSaved() }
        }

        private const val DISPLAY_TIME_KEY = "display_time_key"
        private const val LEGACY_DATE_KEY = "legacy_date_key"
        private const val TIMEZONE_KEY = "timezone_key"
        private const val SAVES_ZONE_KEY = "saves_zone_key"
    }
}
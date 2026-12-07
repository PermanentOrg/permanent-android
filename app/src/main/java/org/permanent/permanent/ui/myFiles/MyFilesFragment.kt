package org.permanent.permanent.ui.myFiles

import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import org.permanent.permanent.ui.VIEWER_WORKSPACE_KEY
import org.permanent.permanent.ui.boundsOnScreen
import org.permanent.permanent.ui.composeComponents.AnimatedTemporarySnackbar
import org.permanent.permanent.ui.composeComponents.TemporarySnackbarType
import androidx.core.os.bundleOf
import androidx.databinding.DataBindingUtil
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.permanent.permanent.DevicePermissionsHelper
import org.permanent.permanent.FeatureFlags
import org.permanent.permanent.R
import org.permanent.permanent.databinding.DialogCancelUploadsBinding
import org.permanent.permanent.databinding.FragmentMyFilesBinding
import org.permanent.permanent.models.AccountEventAction
import org.permanent.permanent.models.Download
import org.permanent.permanent.models.FileSessionData
import org.permanent.permanent.models.NavigationFolder
import org.permanent.permanent.models.NavigationFolderIdentifier
import org.permanent.permanent.models.Record
import org.permanent.permanent.models.RecordType
import org.permanent.permanent.network.models.ChecklistItem
import org.permanent.permanent.ui.PREFS_NAME
import org.permanent.permanent.ui.PermanentBaseFragment
import org.permanent.permanent.ui.PreferencesHelper
import org.permanent.permanent.ui.Workspace
import org.permanent.permanent.ui.activities.MainActivity
import org.permanent.permanent.ui.archives.PARCELABLE_ARCHIVE_KEY
import org.permanent.permanent.ui.fadeInOnScroll
import org.permanent.permanent.ui.hideKeyboardFrom
import org.permanent.permanent.ui.myFiles.checklist.ChecklistBottomSheetFragment
import org.permanent.permanent.ui.myFiles.checklist.ChecklistItemType
import org.permanent.permanent.ui.myFiles.checklist.toChecklistType
import org.permanent.permanent.ui.myFiles.download.DownloadsAdapter
import org.permanent.permanent.ui.myFiles.saveToPermanent.SaveToPermanentFragment
import org.permanent.permanent.ui.openLink
import org.permanent.permanent.ui.public.PublicFragment
import org.permanent.permanent.ui.recordMenu.RecordMenuAnchor
import org.permanent.permanent.ui.recordMenu.RecordMenuFragment
import org.permanent.permanent.ui.recordMenu.RecordUiModel
import org.permanent.permanent.ui.bulkEditMetadata.EditDateTimeFragment
import org.permanent.permanent.ui.recordMenu.SelectionMenuFragment
import org.permanent.permanent.ui.shareManagement.ShareLinkFragment
import org.permanent.permanent.ui.shareManagement.ShareManagementFragment
import org.permanent.permanent.ui.shares.PreviewState
import org.permanent.permanent.ui.shares.SHOW_SCREEN_SIMPLIFIED_KEY
import org.permanent.permanent.ui.shares.URL_TOKEN_KEY
import org.permanent.permanent.ui.storage.RedeemCodeFragment
import org.permanent.permanent.viewmodels.MyFilesViewModel
import org.permanent.permanent.viewmodels.SingleLiveEvent


const val PARCELABLE_RECORD_KEY = "parcelable_record_key"
const val PARCELABLE_FILES_KEY = "parcelable_files_key"

class MyFilesFragment : PermanentBaseFragment() {
    private lateinit var binding: FragmentMyFilesBinding
    private lateinit var viewModel: MyFilesViewModel
    private var shownFolder: NavigationFolder? = null
    private lateinit var downloadsRecyclerView: RecyclerView
    private lateinit var downloadsAdapter: DownloadsAdapter
    private lateinit var recordsRecyclerView: RecyclerView
    private lateinit var recordsAdapter: RecordsAdapter
    private lateinit var recordsListAdapter: RecordsListAdapter
    private lateinit var recordsGridAdapter: RecordsGridAdapter
    private var pagedList: PagedListController? = null
    private var nameInputFragment: NameInputFragment? = null
    private lateinit var prefsHelper: PreferencesHelper
    private var addOptionsFragment: AddOptionsFragment? = null
    private var recordMenuFragment: RecordMenuFragment? = null
    private var saveToPermanentFragment: SaveToPermanentFragment? = null
    private var sortOptionsFragment: SortOptionsFragment? = null
    private var selectionMenuFragment: SelectionMenuFragment? = null
    private var bottomSheetFragment: ChecklistBottomSheetFragment? = null
    private val onRecordSelectedEvent = SingleLiveEvent<Record>()
    private var shouldRefreshCurrentFolder = false
    private var showScreenSimplified = false
    private var islandExpandedWidth = 960
    private var notificationsPermissionAsked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parentFragmentManager.setFragmentResultListener(
            ShareLinkFragment.SHARES_CHANGED_RESULT_KEY, this
        ) { _, _ ->
            viewModel.refreshCurrentFolder()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentMyFilesBinding.inflate(inflater, container, false)
        viewModel = ViewModelProvider(this)[MyFilesViewModel::class.java]

        binding.snackbarComposeView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MaterialTheme {
                    val message by snackbarMessage
                    val type by snackbarType
                    AnimatedTemporarySnackbar(
                        message = message,
                        type = type,
                        onButtonClick = { snackbarMessage.value = "" },
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
        }

        viewModel.sendEvent(AccountEventAction.OPEN_PRIVATE_WORKSPACE, data = mapOf("workspace" to "Private Files"))
        val displayMetrics = DisplayMetrics()
        requireActivity().windowManager.defaultDisplay.getMetrics(displayMetrics)
        islandExpandedWidth = displayMetrics.widthPixels - 50

        val record: Record? = arguments?.getParcelable(PARCELABLE_RECORD_KEY)
        if (record != null) {
            // notification deeplink
            showShareManagementFragment(record)
            arguments?.clear()
        } else {
            prefsHelper = PreferencesHelper(
                requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            )
            val shareLinkUrlToken = prefsHelper.getShareLinkUrlToken()
            val deepLinkArchiveNr = prefsHelper.getDeepLinkArchiveNr()
            val showArchivesScreen = prefsHelper.showArchivesScreen()

            if (!shareLinkUrlToken.isNullOrEmpty()) {
                // click on shareLinkUrl wasn't consumed
                navigateToSharePreviewFragment(shareLinkUrlToken)
            } else if (!deepLinkArchiveNr.isNullOrEmpty()) {
                // click on public profile link wasn't consumed
                navigateToPublicFragment(deepLinkArchiveNr)
            } else if (showArchivesScreen) {
                // click on archive invitations link wasn't consumed
                navigateToArchivesFragment()
                // marking it consumed
                prefsHelper.saveShowArchivesDeepLink(false)
            } else if (prefsHelper.showRedeemCodeScreen()) {
                // click on redeem code link wasn't consumed
                val bundle = bundleOf(RedeemCodeFragment.DEEPLINK_PROMO_CODE_KEY to prefsHelper.getPromoCode())
                findNavController().navigate(R.id.action_myFilesFragment_to_redeemCodeFragment, bundle)
                // marking it consumed
                prefsHelper.saveShowRedeemCodeDeepLink(false)
                prefsHelper.savePromoCodeFromDeepLink("")
            } else {
                binding.executePendingBindings()
                binding.lifecycleOwner = this
                binding.viewModel = viewModel

                viewModel.set(parentFragmentManager)
                viewModel.initUploadsRecyclerView(binding.rvUploads, this)
                viewModel.initSwipeRefreshLayout(binding.swipeRefreshLayout)
                viewModel.loadRootFiles()
                initDownloadsRecyclerView(binding.rvDownloads)
                viewModel.getHideChecklist()
                viewModel.registerDeviceForFCM()
                requestNotificationsPermissionIfNeeded()

                arguments?.takeIf { it.containsKey(SHOW_SCREEN_SIMPLIFIED_KEY) }?.apply {
                    showScreenSimplified = getBoolean(SHOW_SCREEN_SIMPLIFIED_KEY)
                    if (showScreenSimplified) viewModel.setShowScreenSimplified()
                }
                initFilesRecyclerView(binding.rvFiles, showScreenSimplified)

                arguments?.getParcelableArrayList<Uri>(MainActivity.SAVE_TO_PERMANENT_FILE_URIS_KEY)
                    ?.let { showSaveToPermanentFragment(it) }

                if (viewModel.isRelocationMode.value == true) resizeIslandWidthAnimated(
                    binding.flFloatingActionIsland.width,
                    islandExpandedWidth
                )
            }
        }
        return binding.root
    }

    // Asked next to the FCM registration, so the prompt appears when the device
    // is actually about to receive push. Once per instance: see FilesContainerFragment.onCreate.
    private fun requestNotificationsPermissionIfNeeded() {
        if (notificationsPermissionAsked) return
        notificationsPermissionAsked = true
        val permissionsHelper = DevicePermissionsHelper()
        if (!permissionsHelper.hasNotificationsPermission(requireContext())) {
            permissionsHelper.requestNotificationsPermission(this)
        }
    }

    private fun navigateToSharePreviewFragment(shareLinkUrlToken: String) {
        val bundle = bundleOf(URL_TOKEN_KEY to shareLinkUrlToken)
        findNavController().navigate(R.id.action_myFilesFragment_to_sharePreviewFragment, bundle)
    }

    private fun navigateToPublicFragment(deepLinkArchiveNr: String) {
        val bundle = bundleOf(PublicFragment.ARCHIVE_NR to deepLinkArchiveNr)
        findNavController().navigate(R.id.action_myFilesFragment_to_publicFragment, bundle)
    }

    private fun navigateToArchivesFragment() {
        findNavController().navigate(R.id.action_myFilesFragment_to_archivesFragment)
    }

    private var snackbarMessage = mutableStateOf("")
    private var snackbarType = mutableStateOf(TemporarySnackbarType.SUCCESS)

    private val onShowMessage = Observer<String> { message ->
        snackbarType.value = TemporarySnackbarType.SUCCESS
        snackbarMessage.value = message
    }

    private val onShowErrorMessage = Observer<String> { message ->
        snackbarType.value = TemporarySnackbarType.ERROR
        snackbarMessage.value = message
    }

    private val onShowQuotaExceeded = Observer<Void?> {
        val alertDialog: AlertDialog.Builder = AlertDialog.Builder(activity)
        alertDialog.setTitle(R.string.my_files_quota_exceeded_title)
        alertDialog.setMessage(R.string.my_files_quota_exceeded_message)
        alertDialog.setPositiveButton(R.string.ok) { _, _ -> }
        val alert: AlertDialog = alertDialog.create()
        alert.setCanceledOnTouchOutside(false)
        alert.show()
    }

    private val onFilesSelectedToUpload = Observer<MutableList<Uri>> { fileUriList ->
        if (fileUriList.isNotEmpty()) {
            viewModel.uploadToCurrentFolder(fileUriList)
            fileUriList.clear()
        }
    }

    private val onFilesUploadRequest = Observer<Pair<Record?, List<Uri>>> {
        it.first?.let { folderRecord -> viewModel.onRecordClick(folderRecord) }
        viewModel.uploadToCurrentFolder(it.second)
    }

    private val onDownloadFinished = Observer<Download> { download ->
        downloadsAdapter.remove(download)
    }

    private val onDownloadsRetrieved = Observer<MutableList<Download>> {
        downloadsAdapter.set(it)
    }

    private val onRecordsRetrieved = Observer<List<Record>> {
        scrollToTopOnFolderChange(viewModel.currentFolder.value)
        recordsAdapter.setRecords(it)
    }

    // A refresh keeps the same NavigationFolder instance, so only navigation resets the scroll.
    private fun scrollToTopOnFolderChange(folder: NavigationFolder?) {
        if (folder === shownFolder) return
        shownFolder = folder
        scrollToTop()
    }

    private fun scrollToTop() {
        binding.appBarLayout.setExpanded(true, false)
        binding.rvFiles.scrollToPosition(0)
    }

    private val onNewTemporaryFiles = Observer<MutableList<Record>> {
        recordsAdapter.addRecords(it)
    }

    private val onRecordsAppended = Observer<List<Record>> {
        recordsAdapter.appendRecords(it)
    }

    private val onListFooter = Observer<ListFooter> {
        pagedList?.setFooter(it)
    }

    private val onShowRecordSearchFragment = Observer<Void?> {
        findNavController().navigate(
            R.id.action_myFilesFragment_to_recordSearchFragment,
            bundleOf(VIEWER_WORKSPACE_KEY to Workspace.FILE_VIEW_PRIVATE_FILES)
        )
    }

    private fun showSaveToPermanentFragment(uris: ArrayList<Uri>) {
        saveToPermanentFragment = SaveToPermanentFragment()
        saveToPermanentFragment?.setBundleArguments(uris)
        saveToPermanentFragment?.show(parentFragmentManager, saveToPermanentFragment?.tag)
    }

    private val onShowAddOptionsFragment = Observer<NavigationFolderIdentifier> {
        addOptionsFragment = AddOptionsFragment()
        addOptionsFragment?.setBundleArguments(it, false)
        addOptionsFragment?.show(parentFragmentManager, addOptionsFragment?.tag)
        addOptionsFragment?.getOnRefreshFolder()?.observe(this, onRefreshFolder)
    }

    private val onShowRecordMenuFragment = Observer<Pair<Record, RecordMenuAnchor?>> { (record, anchor) ->
        recordMenuFragment = RecordMenuFragment()
        recordMenuFragment?.setBundleArguments(
            record, Workspace.PRIVATE_FILES,
            anchor = anchor?.withRoundWashOut(binding.fabAdd, binding.fabChecklist)
        )
        recordMenuFragment?.show(parentFragmentManager, recordMenuFragment?.tag)
        recordMenuFragment?.getOnRecordPublishRequest()?.observe(this, onRecordPublishObserver)
        recordMenuFragment?.getOnFileDownloadRequest()?.observe(this, onFileDownloadObserver)
        recordMenuFragment?.getOnRecordRenameRequest()?.observe(this, onRecordRenameObserver)
        recordMenuFragment?.getOnRecordDateChanged()?.observe(this, onRecordDateChangedObserver)
        recordMenuFragment?.getOnRecordRelocateRequest()?.observe(this, onRecordRelocateObserver)
        recordMenuFragment?.getOnRecordDeleteRequest()?.observe(this, onRecordDeleteObserver)
    }

    private val onShowSortOptionsFragment = Observer<SortType> {
        sortOptionsFragment = SortOptionsFragment()
        val anchor = if (FeatureFlags.useStelaMigration) binding.llSortRow.boundsOnScreen() else null
        sortOptionsFragment?.setBundleArguments(it, anchor)
        sortOptionsFragment?.show(parentFragmentManager, sortOptionsFragment?.tag)
        sortOptionsFragment?.getOnSortRequest()?.observe(this, onSortRequest)
    }

    private val onFileDownloadObserver = Observer<Record> {
        viewModel.download(it)
    }

    private val onRecordDeleteObserver = Observer<Record> { record ->
        viewModel.delete(record)
    }

    private val onRecordPublishObserver = Observer<Record> { record ->
        val fragment = PublishFragment.forRecord(record)
        fragment.setOnPublishConfirmedCallback { viewModel.publishRecord(record) }
        fragment.show(parentFragmentManager, fragment.tag)
    }

    private val onRecordDateChangedObserver = Observer<Record> {
        viewModel.refreshCurrentFolder()
    }

    private val onRecordRenameObserver = Observer<Record> { record ->
        nameInputFragment = NameInputFragment.forRename(record)
        nameInputFragment?.setOnCompletedCallback {
            viewModel.refreshCurrentFolder()
            val message = if (record.type == RecordType.FOLDER)
                getString(R.string.rename_folder_success)
            else
                getString(R.string.rename_file_success)
            snackbarType.value = TemporarySnackbarType.SUCCESS
            snackbarMessage.value = message
        }
        nameInputFragment?.show(parentFragmentManager, nameInputFragment?.tag)
    }

    private val onCancelAllUploads = Observer<Void?> {
        val dialogBinding: DialogCancelUploadsBinding = DataBindingUtil.inflate(
            LayoutInflater.from(context), R.layout.dialog_cancel_uploads, null, false
        )
        val alert = AlertDialog.Builder(context).setView(dialogBinding.root).create()

        dialogBinding.btnCancelAll.setOnClickListener {
            viewModel.cancelAllUploads()
            alert.dismiss()
        }
        dialogBinding.btnNo.setOnClickListener {
            alert.dismiss()
        }
        alert.show()
    }

    private val onFileViewRequest = Observer<ArrayList<Record>> {
        FileSessionData.records = it
        FileSessionData.workspace = Workspace.FILE_VIEW_PRIVATE_FILES
        findNavController().navigate(R.id.action_myFilesFragment_to_fileActivity)
    }

    private val onRecordSelectedObserver = Observer<Record> {
        onRecordSelectedEvent.value = it
    }

    private fun showShareManagementFragment(record: Record?) {
        val shareManagementFragment = ShareManagementFragment()
        shareManagementFragment.setBundleArguments(record, null)
        shareManagementFragment.show(parentFragmentManager, shareManagementFragment.tag)
    }

    private val shrinkIslandRequestObserver = Observer<Void?> {
        resizeIslandWidthAnimated(binding.flFloatingActionIsland.width, ISLAND_WIDTH_SMALL)
    }

    private val expandIslandRequestObserver = Observer<Void?> {
        resizeIslandWidthAnimated(binding.flFloatingActionIsland.width, islandExpandedWidth)
    }

    private val refreshCurrentFolderObserver = Observer<Void?> {
        viewModel.refreshCurrentFolder()
    }

    private val showSelectionMenuObserver = Observer<List<RecordUiModel>> {
        selectionMenuFragment = SelectionMenuFragment()
        selectionMenuFragment?.setSelectedRecords(it, viewModel.canAdjustDateOfSelection())
        selectionMenuFragment?.show(parentFragmentManager, selectionMenuFragment?.tag)
        selectionMenuFragment?.getOnSelectionModifyRequest()?.observe(this, onSelectionModifyObserver)
    }

    private val showAdjustDateObserver = Observer<ArrayList<Record>> {
        EditDateTimeFragment.showFor(parentFragmentManager, requireContext(), it) { viewModel.refreshCurrentFolder() }
    }

    private val showEditMetadataScreenObserver = Observer<MutableList<Record>> {
        val bundle = bundleOf(PARCELABLE_FILES_KEY to it)
        findNavController().navigate(R.id.action_myFilesFragment_to_editMetadataFragment, bundle)
    }

    private val openChecklistBottomSheetObserver = Observer<Void?> {
        bottomSheetFragment = ChecklistBottomSheetFragment()
        bottomSheetFragment?.show(parentFragmentManager, "ChecklistBottomSheet")
        bottomSheetFragment?.getOnChecklistItemClick()?.observe(this, onChecklistItemClickObserver)
        bottomSheetFragment?.getHideChecklistButton()?.observe(this, onHideChecklistButtonObserver)
    }

    private val onChecklistItemClickObserver = Observer<ChecklistItem> {
        when (it.toChecklistType()) {
            ChecklistItemType.STORAGE_REDEEMED -> findNavController().navigate(R.id.redeemCodeFragment)
            ChecklistItemType.LEGACY_CONTACT -> findNavController().navigate(R.id.legacyContactFragment)
            ChecklistItemType.ARCHIVE_STEWARD -> {
                val bundle = bundleOf(PARCELABLE_ARCHIVE_KEY to viewModel.getCurrentArchive())
                findNavController().navigate(R.id.archiveStewardFragment, bundle)
            }
            ChecklistItemType.FIRST_UPLOAD -> context?.openLink("https://permanent.zohodesk.com/portal/en/kb/articles/uploading-files-mobile-apps")
            ChecklistItemType.ARCHIVE_PROFILE -> {
                val bundle = bundleOf(PublicFragment.OPEN_PROFILE_TAB to true)
                findNavController().navigate(R.id.publicFragment, bundle)
            }
            ChecklistItemType.PUBLISH_CONTENT -> context?.openLink("https://permanent.zohodesk.com/portal/en/kb/articles/how-to-publish-a-file-or-folder-mobile")
            ChecklistItemType.ARCHIVE_CREATED, null -> {}
        }
    }

    private val onHideChecklistButtonObserver = Observer<Void?> {
        viewModel.hideChecklistButton()
    }

    private val onSelectionModifyObserver = Observer<ModificationType> { modificationType ->
        viewModel.onSelectionModifyBtnClick(modificationType)
    }

    private val onRecordRelocateObserver = Observer<Pair<Record, ModificationType>> {
        viewModel.setRelocationMode(Pair(mutableListOf(it.first), it.second))
        lifecycleScope.launch {
            delay(DELAY_TO_RESIZE_MILLIS)
            resizeIslandWidthAnimated(binding.flFloatingActionIsland.width, islandExpandedWidth)
        }
    }

    private fun resizeIslandWidthAnimated(currentWidth: Int, newWidth: Int) {
        val widthAnimator = ValueAnimator.ofInt(currentWidth, newWidth)
        widthAnimator.duration = RESIZE_DURATION_MILLIS
        widthAnimator.interpolator = DecelerateInterpolator()
        widthAnimator.addUpdateListener { animation ->
            binding.flFloatingActionIsland.layoutParams.width = animation.animatedValue as Int
            binding.flFloatingActionIsland.requestLayout()
        }
        widthAnimator.start()
    }

    private val onSortRequest = Observer<SortType> {
        viewModel.setSortType(it)
        // A new sort lists from page 1, so the list starts from the top.
        if (FeatureFlags.useStelaMigration) scrollToTop()
    }

    private val onRefreshFolder = Observer<Void?> {
        viewModel.refreshCurrentFolder()
        snackbarType.value = TemporarySnackbarType.SUCCESS
        snackbarMessage.value = getString(R.string.new_folder_created)
    }

    private val onChangeViewMode = Observer<Boolean> { isListViewMode ->
        prefsHelper.saveIsListViewMode(isListViewMode)
        val records = recordsAdapter.getRecords()
        val pagedList = pagedList
        if (pagedList != null) {
            recordsAdapter = if (isListViewMode) recordsListAdapter else recordsGridAdapter
            pagedList.attach(recordsAdapter, isGrid = !isListViewMode)
            recordsAdapter.setRecords(records)
        } else recordsRecyclerView.apply {
            if (isListViewMode) {
                layoutManager = LinearLayoutManager(context)
                recordsAdapter = recordsListAdapter
            } else {
                layoutManager = GridLayoutManager(context, 2)
                recordsAdapter = recordsGridAdapter
            }
            adapter = recordsAdapter
            recordsAdapter.setRecords(records)
        }
    }

    private val onCurrentArchiveChangedObserver = Observer<Void?> {
        viewModel.loadRootFiles()
    }

    private fun initDownloadsRecyclerView(rvDownloads: RecyclerView) {
        downloadsRecyclerView = rvDownloads
        downloadsAdapter = DownloadsAdapter(this, viewModel)
        viewModel.setExistsDownloads(downloadsAdapter.getExistsDownloads())
        downloadsRecyclerView.apply {
            setHasFixedSize(true)
            layoutManager = LinearLayoutManager(context)
            adapter = downloadsAdapter
        }
    }

    private fun initFilesRecyclerView(rvFiles: RecyclerView, showScreenSimplified: Boolean) {
        recordsRecyclerView = rvFiles
        recordsListAdapter = RecordsListAdapter(
            this,
            showScreenSimplified,
            viewModel.getIsRelocationMode(),
            viewModel.getIsSelectionMode(),
            isForSharesScreen = false,
            isForSearchScreen = false,
            recordListener = viewModel,
            showPendingInvitationsBadge = true
        )
        recordsGridAdapter = RecordsGridAdapter(
            this,
            showScreenSimplified,
            viewModel.getIsRelocationMode(),
            viewModel.getIsSelectionMode(),
            MutableLiveData(PreviewState.ACCESS_GRANTED),
            recordListener = viewModel,
            showPendingInvitationsBadge = true
        )
        val isListViewMode = prefsHelper.isListViewMode()
        viewModel.setIsListViewMode(isListViewMode)
        if (FeatureFlags.useStelaMigration) {
            val pagedList = PagedListController(
                recordsRecyclerView,
                onEndReached = viewModel::onListEndReached,
                onRetry = viewModel::onRetryNextPageClick
            )
            this.pagedList = pagedList
            binding.rvFiles.fadeInOnScroll(binding.vStickyFade)
            recordsAdapter = if (isListViewMode) recordsListAdapter else recordsGridAdapter
            pagedList.attach(recordsAdapter, isGrid = !isListViewMode)
            return
        }
        recordsRecyclerView.apply {
            if (isListViewMode) {
                recordsAdapter = recordsListAdapter
                layoutManager = LinearLayoutManager(context)
            } else {
                recordsAdapter = recordsGridAdapter
                layoutManager = GridLayoutManager(context, 2)
            }
            adapter = recordsAdapter
            setHasFixedSize(true)
        }
    }

    fun getOnRecordSelected(): MutableLiveData<Record> = onRecordSelectedEvent

    override fun connectViewModelEvents() {
        viewModel.getOnShowMessage().observe(this, onShowMessage)
        viewModel.getOnShowErrorMessage().observe(this, onShowErrorMessage)
        viewModel.getOnShowQuotaExceeded().observe(this, onShowQuotaExceeded)
        viewModel.getOnChangeViewMode().observe(this, onChangeViewMode)
        viewModel.getOnDownloadsRetrieved().observe(this, onDownloadsRetrieved)
        viewModel.getOnDownloadFinished().observe(this, onDownloadFinished)
        viewModel.getOnRecordsRetrieved().observe(this, onRecordsRetrieved)
        viewModel.getOnNewTemporaryFiles().observe(this, onNewTemporaryFiles)
        viewModel.getOnRecordsAppended().observe(this, onRecordsAppended)
        viewModel.getListFooter().observe(this, onListFooter)
        viewModel.getOnShowAddOptionsFragment().observe(this, onShowAddOptionsFragment)
        viewModel.getShowRecordMenuRequest().observe(this, onShowRecordMenuFragment)
        viewModel.getOnShowRecordSearchFragment().observe(this, onShowRecordSearchFragment)
        viewModel.getOnShowSortOptionsFragment().observe(this, onShowSortOptionsFragment)
        viewModel.getOnRecordDeleteRequest().observe(this, onRecordDeleteObserver)
        viewModel.getOnCancelAllUploads().observe(this, onCancelAllUploads)
        viewModel.getOnFileViewRequest().observe(this, onFileViewRequest)
        viewModel.getOnRecordSelected().observe(this, onRecordSelectedObserver)
        viewModel.getShrinkIslandRequest().observe(this, shrinkIslandRequestObserver)
        viewModel.getExpandIslandRequest().observe(this, expandIslandRequestObserver)
        viewModel.getRefreshCurrentFolderRequest().observe(this, refreshCurrentFolderObserver)
        viewModel.getShowSelectionOptionsRequest().observe(this, showSelectionMenuObserver)
        viewModel.getShowAdjustDateRequest().observe(this, showAdjustDateObserver)
        viewModel.getShowEditMetadataScreenRequest().observe(this, showEditMetadataScreenObserver)
        viewModel.getOpenChecklistBottomSheet().observe(this, openChecklistBottomSheetObserver)
        addOptionsFragment?.getOnFilesSelected()?.observe(this, onFilesSelectedToUpload)
        saveToPermanentFragment?.getOnFilesUploadRequest()?.observe(this, onFilesUploadRequest)
        saveToPermanentFragment?.getOnCurrentArchiveChangedEvent()
            ?.observe(this, onCurrentArchiveChangedObserver)
    }

    override fun disconnectViewModelEvents() {
        viewModel.getOnShowMessage().removeObserver(onShowMessage)
        viewModel.getOnShowErrorMessage().removeObserver(onShowErrorMessage)
        viewModel.getOnShowQuotaExceeded().removeObserver(onShowQuotaExceeded)
        viewModel.getOnChangeViewMode().removeObserver(onChangeViewMode)
        viewModel.getOnDownloadsRetrieved().removeObserver(onDownloadsRetrieved)
        viewModel.getOnDownloadFinished().removeObserver(onDownloadFinished)
        viewModel.getOnRecordsRetrieved().removeObserver(onRecordsRetrieved)
        viewModel.getOnNewTemporaryFiles().removeObserver(onNewTemporaryFiles)
        viewModel.getOnRecordsAppended().removeObserver(onRecordsAppended)
        viewModel.getListFooter().removeObserver(onListFooter)
        viewModel.getOnShowAddOptionsFragment().removeObserver(onShowAddOptionsFragment)
        viewModel.getShowRecordMenuRequest().removeObserver(onShowRecordMenuFragment)
        viewModel.getOnShowRecordSearchFragment().removeObserver(onShowRecordSearchFragment)
        viewModel.getOnShowSortOptionsFragment().removeObserver(onShowSortOptionsFragment)
        viewModel.getOnRecordDeleteRequest().removeObserver(onRecordDeleteObserver)
        viewModel.getOnCancelAllUploads().removeObserver(onCancelAllUploads)
        viewModel.getOnFileViewRequest().removeObserver(onFileViewRequest)
        viewModel.getOnRecordSelected().removeObserver(onRecordSelectedObserver)
        viewModel.getShrinkIslandRequest().removeObserver(shrinkIslandRequestObserver)
        viewModel.getExpandIslandRequest().removeObserver(expandIslandRequestObserver)
        viewModel.getRefreshCurrentFolderRequest().removeObserver(refreshCurrentFolderObserver)
        viewModel.getShowSelectionOptionsRequest().removeObserver(showSelectionMenuObserver)
        viewModel.getShowAdjustDateRequest().removeObserver(showAdjustDateObserver)
        viewModel.getShowEditMetadataScreenRequest().removeObserver(showEditMetadataScreenObserver)
        viewModel.getOpenChecklistBottomSheet().removeObserver(openChecklistBottomSheetObserver)
        bottomSheetFragment?.getOnChecklistItemClick()?.removeObserver(onChecklistItemClickObserver)
        bottomSheetFragment?.getHideChecklistButton()?.removeObserver(onHideChecklistButtonObserver)
        addOptionsFragment?.getOnFilesSelected()?.removeObserver(onFilesSelectedToUpload)
        addOptionsFragment?.getOnRefreshFolder()?.removeObserver(onRefreshFolder)
        saveToPermanentFragment?.getOnFilesUploadRequest()?.removeObserver(onFilesUploadRequest)
        saveToPermanentFragment?.getOnCurrentArchiveChangedEvent()
            ?.removeObserver(onCurrentArchiveChangedObserver)
        recordMenuFragment?.getOnRecordPublishRequest()?.removeObserver(onRecordPublishObserver)
        recordMenuFragment?.getOnFileDownloadRequest()?.removeObserver(onFileDownloadObserver)
        recordMenuFragment?.getOnRecordRenameRequest()?.removeObserver(onRecordRenameObserver)
        recordMenuFragment?.getOnRecordDateChanged()?.removeObserver(onRecordDateChangedObserver)
        recordMenuFragment?.getOnRecordRelocateRequest()?.removeObserver(onRecordRelocateObserver)
        recordMenuFragment?.getOnRecordDeleteRequest()?.removeObserver(onRecordDeleteObserver)
        sortOptionsFragment?.getOnSortRequest()?.removeObserver(onSortRequest)
        selectionMenuFragment?.getOnSelectionModifyRequest()?.removeObserver(onSelectionModifyObserver)
    }

    override fun onResume() {
        super.onResume()
        connectViewModelEvents()
        if (shouldRefreshCurrentFolder) viewModel.refreshCurrentFolder()
        shouldRefreshCurrentFolder = true
        binding.root.windowToken?.let { context?.hideKeyboardFrom(binding.root.windowToken) }
    }

    override fun onPause() {
        super.onPause()
        disconnectViewModelEvents()
    }

    companion object {
        const val ISLAND_WIDTH_SMALL = 160
        const val RESIZE_DURATION_MILLIS = 500L
        const val DELAY_TO_RESIZE_MILLIS = 500L
    }
}
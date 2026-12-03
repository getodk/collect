package org.odk.collect.android.formmanagement

import androidx.lifecycle.LiveData
import androidx.lifecycle.asLiveData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.odk.collect.android.formmanagement.download.FormDownloadException
import org.odk.collect.android.formmanagement.download.ServerFormDownloader
import org.odk.collect.android.formmanagement.download.downloadAndProcessForms
import org.odk.collect.android.formmanagement.download.downloadForms
import org.odk.collect.android.formmanagement.metadata.FormMetadataParser
import org.odk.collect.android.notifications.Notifier
import org.odk.collect.android.projects.ProjectDependencyModule
import org.odk.collect.android.state.DataKeys
import org.odk.collect.androidshared.data.AppState
import org.odk.collect.androidshared.data.DataService
import org.odk.collect.forms.Form
import org.odk.collect.forms.FormSourceException
import org.odk.collect.projects.ProjectDependencyFactory
import org.odk.collect.settings.enums.FormUpdateMode
import org.odk.collect.settings.enums.getFormUpdateMode
import org.odk.collect.settings.keys.ProjectKeys
import org.odk.collect.shared.TempFiles
import org.odk.collect.shared.result.Result
import org.odk.collect.shared.result.onError
import java.util.function.Supplier

class FormsDataService(
    appState: AppState,
    private val notifier: Notifier,
    private val projectDependencyModuleFactory: ProjectDependencyFactory<ProjectDependencyModule>,
    private val clock: Supplier<Long>
) : DataService(appState) {

    private val forms by qualifiedData(DataKeys.FORMS, emptyList<Form>()) { projectId ->
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        projectDependencies.formsRepository.all
    }

    private val formsCount by qualifiedData(DataKeys.FORMS_COUNT, 0) { projectId ->
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        projectDependencies.formsRepository.all.filter { !it.isDeleted }.size
    }

    private val syncing by qualifiedData(DataKeys.SYNC_STATUS_SYNCING, false)
    private val serverError by qualifiedData<FormSourceException?>(DataKeys.SYNC_STATUS_ERROR, null)
    private val diskError by qualifiedData<String?>(DataKeys.DISK_ERROR, null)

    fun getForms(projectId: String): Flow<List<Form>> {
        return forms.flow(projectId)
    }

    fun getFormsCount(projectId: String): StateFlow<Int> = formsCount.flow(projectId)

    fun isSyncing(projectId: String): LiveData<Boolean> {
        return syncing.flow(projectId).asLiveData()
    }

    fun getServerError(projectId: String): LiveData<FormSourceException?> {
        return serverError.flow(projectId).asLiveData()
    }

    fun getDiskError(projectId: String): LiveData<String?> {
        return diskError.flow(projectId).asLiveData()
    }

    fun clear(projectId: String) {
        serverError.set(projectId, null)
    }

    fun refresh(projectId: String) {
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        projectDependencies.formsLock.withLock { acquiredLock ->
            if (acquiredLock) {
                startSync(projectId)

                if (projectDependencies.generalSettings.getFormUpdateMode() != FormUpdateMode.MATCH_EXACTLY) {
                    syncWithStorage(projectId)
                }

                update(projectId)
                finishSyncWithStorage(projectId)
            }
        }
    }

    fun downloadForms(
        projectId: String,
        forms: List<ServerFormDetails>,
        progressReporter: (Int, Int) -> Unit,
        isCancelled: () -> Boolean
    ): Map<ServerFormDetails, FormDownloadException?> {
        val results = mutableMapOf<ServerFormDetails, FormDownloadException?>()

        val projectDependencyModule = projectDependencyModuleFactory.create(projectId)
        projectDependencyModule.formsLock.withLock { acquiredLock ->
            if (acquiredLock) {
                val formDownloader =
                    formDownloader(projectDependencyModule, clock)

                results.putAll(
                    formDownloader.downloadAndProcessForms(
                        forms,
                        progressReporter,
                        isCancelled
                    )
                )
            }
        }
        return results
    }

    /**
     * Downloads updates for the project's already downloaded forms. If Automatic download is
     * disabled the user will just be notified that there are updates available.
     */
    fun downloadUpdates(projectId: String) {
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        projectDependencies.formsLock.withLock { acquiredLock ->
            if (acquiredLock) {
                syncWithStorage(projectId)

                val formDownloader = formDownloader(projectDependencies, clock)

                try {
                    val serverForms = ServerFormUseCases.fetchFormDetails(
                        projectDependencies.formsRepository,
                        projectDependencies.formSource
                    )
                    val updatedForms = serverForms.filter { it.isUpdated() }
                    if (updatedForms.isNotEmpty()) {
                        if (projectDependencies.generalSettings.getBoolean(ProjectKeys.KEY_AUTOMATIC_UPDATE)) {
                            val results = formDownloader.downloadAndProcessForms(
                                updatedForms
                            )

                            notifier.onUpdatesDownloaded(results, projectId)
                        } else {
                            notifier.onUpdatesAvailable(updatedForms, projectId)
                        }
                    }

                    update(projectId)
                } catch (_: FormSourceException) {
                    // Ignored
                }
            }
        }
    }

    /**
     * Downloads new forms, updates existing forms and deletes forms that are no longer part of
     * the project's form list.
     */
    @JvmOverloads
    fun matchFormsWithServer(
        projectId: String,
        notify: Boolean = true,
        isStopped: (() -> Boolean) = { false }
    ): Boolean {
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        return projectDependencies.formsLock.withLock { acquiredLock ->
            if (acquiredLock) {
                startSync(projectId)
                val exception = try {
                    val formsRepository = projectDependencies.formsRepository
                    val instancesRepository = projectDependencies.instancesRepository
                    val formList = ServerFormUseCases.fetchFormDetails(
                        formsRepository,
                        projectDependencies.formSource
                    )

                    val formsOnDevice: List<Form> = formsRepository.getAll()
                    val formsToDelete = formsOnDevice
                        .filterNot { deviceForm -> formList.any { it.formId == deviceForm.formId } }
                    val formsToDownload = formList
                        .filter { it.type != ServerFormDetails.Type.OnDevice }

                    formsToDelete
                        .forEach {
                            LocalFormUseCases.deleteForm(
                                formsRepository,
                                instancesRepository,
                                it.dbId
                            )
                        }

                    val formDownloader = formDownloader(projectDependencies, clock)
                    val downloadResults = formDownloader.downloadForms(formsToDownload, null, null)
                    if (downloadResults.any { it is Result.Error }) {
                        throw FormSourceException.FetchError()
                    }

                    val processResults =
                        downloadResults.filterIsInstance<Result.Success<FormDownload, FormDownloadException>>()
                            .map {
                                formDownloader.processForm(it.value)
                            }
                    if (processResults.any { it is Result.Error }) {
                        throw FormSourceException.FetchError()
                    }

                    if (notify) {
                        notifier.onSync(null, projectId)
                    }

                    null
                } catch (e: FormSourceException) {
                    if (notify) {
                        notifier.onSync(e, projectId)
                    } else if (isStopped()) {
                        notifier.onSyncStopped(projectId)
                    }

                    e
                }

                update(projectId)
                finishSyncWithServer(projectId, exception)
                exception == null
            } else {
                false
            }
        }
    }

    fun downloadFormList(projectId: String, isStopped: () -> Boolean): DownloadFormListResult {
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        val formProcessingQueue = projectDependencies.formProcessingQueue
        return formProcessingQueue.set {
            if (hasLock) {
                syncing.set(projectId, true)

                val result = try {
                    val formsRepository = projectDependencies.formsRepository
                    val instancesRepository = projectDependencies.instancesRepository
                    val formList = ServerFormUseCases.fetchFormDetails(
                        formsRepository,
                        projectDependencies.formSource
                    )

                    val formsOnDevice: List<Form> = formsRepository.getAll()
                    val formsToDelete = formsOnDevice
                        .filterNot { deviceForm -> formList.any { it.formId == deviceForm.formId } }
                    val formsToDownload = formList
                        .filter { it.type != ServerFormDetails.Type.OnDevice }

                    formsToDelete
                        .forEach {
                            LocalFormUseCases.deleteForm(
                                formsRepository,
                                instancesRepository,
                                it.dbId
                            )
                        }

                    val formDownloader = formDownloader(projectDependencies, clock)
                    val downloadResults = formDownloader.downloadForms(formsToDownload, null, null)

                    val successes =
                        downloadResults.filterIsInstance<Result.Success<FormDownload, FormDownloadException>>()
                    val errors =
                        downloadResults.filterIsInstance<Result.Error<FormDownload, FormDownloadException>>()

                    if (errors.isNotEmpty()) {
                        DownloadFormListResult.ERROR
                    } else {
                        replace(successes.map { it.value })
                        DownloadFormListResult.SUCCESS
                    }
                } catch (e: FormSourceException) {
                    replace(emptyList())

                    if (isStopped()) {
                        DownloadFormListResult.STOPPED
                    } else {
                        DownloadFormListResult.ERROR
                    }
                }

                syncing.set(projectId, false)
                result
            } else {
                DownloadFormListResult.BLOCKED
            }
        }
    }

    fun processFormList(projectId: String, downloadFormListResult: DownloadFormListResult) {
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        projectDependencies.formsLock.withLock { acquiredLock ->
            if (acquiredLock) {
                startSync(projectId)

                val formProcessingQueue =
                    projectDependencyModuleFactory.create(projectId).formProcessingQueue

                var errorProcessing = false
                formProcessingQueue.consume { formDownloads ->
                    val formDownloader = formDownloader(projectDependencies, clock)
                    formDownloads.forEach {
                        formDownloader.processForm(it).onError { errorProcessing = true }
                    }

                    update(projectId)
                }

                when {
                    downloadFormListResult == DownloadFormListResult.ERROR || errorProcessing -> {
                        notifier.onSync(FormSourceException.FetchError(), projectId)
                        finishSyncWithServer(projectId, FormSourceException.FetchError())
                    }

                    downloadFormListResult == DownloadFormListResult.STOPPED -> {
                        notifier.onSyncStopped(projectId)
                        finishSyncWithServer(projectId, null)
                    }

                    downloadFormListResult == DownloadFormListResult.SUCCESS || downloadFormListResult == DownloadFormListResult.BLOCKED -> {
                        notifier.onSync(null, projectId)
                        finishSyncWithServer(projectId, null)
                    }
                }
            }
        }
    }

    fun deleteForm(projectId: String, formId: Long) {
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        LocalFormUseCases.deleteForm(
            projectDependencies.formsRepository,
            projectDependencies.instancesRepository,
            formId
        )

        update(projectId)
    }

    private fun syncWithStorage(projectId: String) {
        val projectDependencies = projectDependencyModuleFactory.create(projectId)
        val error = LocalFormUseCases.synchronizeWithDisk(
            projectDependencies.formsRepository,
            projectDependencies.formsDir
        )

        diskError.set(projectId, error)
    }

    private fun startSync(projectId: String) {
        syncing.set(projectId, true)
    }

    private fun finishSyncWithServer(projectId: String, exception: FormSourceException? = null) {
        serverError.set(projectId, exception)
        syncing.set(projectId, false)
    }

    private fun finishSyncWithStorage(projectId: String) {
        syncing.set(projectId, false)
    }

    enum class DownloadFormListResult {
        SUCCESS,
        ERROR,
        STOPPED,
        BLOCKED
    }
}

private fun formDownloader(
    projectDependencyModule: ProjectDependencyModule,
    clock: Supplier<Long>
): ServerFormDownloader {
    return ServerFormDownloader(
        projectDependencyModule.formSource,
        projectDependencyModule.formsRepository,
        TempFiles.createTempDir(),
        projectDependencyModule.formsDir,
        FormMetadataParser,
        clock,
        projectDependencyModule.entitiesRepository,
        projectDependencyModule.entitySource
    )
}

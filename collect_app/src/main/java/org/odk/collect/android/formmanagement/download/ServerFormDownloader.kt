package org.odk.collect.android.formmanagement.download

import org.odk.collect.android.formmanagement.FormDownload
import org.odk.collect.android.formmanagement.MediaFilesDownload
import org.odk.collect.android.formmanagement.ServerFormDetails
import org.odk.collect.android.formmanagement.ServerFormUseCases
import org.odk.collect.android.formmanagement.ServerFormUseCases.ingestEntityListsFromDownload
import org.odk.collect.android.formmanagement.download.FormDownloadException.DiskError
import org.odk.collect.android.formmanagement.download.FormDownloadException.DownloadingInterrupted
import org.odk.collect.android.formmanagement.download.FormDownloadException.FormParsingError
import org.odk.collect.android.formmanagement.download.FormDownloadException.FormSourceError
import org.odk.collect.android.formmanagement.download.FormDownloadException.FormWithNoHash
import org.odk.collect.android.formmanagement.download.FormDownloadException.InvalidSubmission
import org.odk.collect.android.formmanagement.download.FormDownloader.ProgressReporter
import org.odk.collect.android.formmanagement.metadata.FormMetadata
import org.odk.collect.android.formmanagement.metadata.FormMetadataParser
import org.odk.collect.android.utilities.FileUtils
import org.odk.collect.android.utilities.FormNameUtils
import org.odk.collect.androidshared.utils.Validator.isUrlValid
import org.odk.collect.async.OngoingWorkListener
import org.odk.collect.entities.server.EntitySource
import org.odk.collect.entities.storage.EntitiesRepository
import org.odk.collect.forms.Form
import org.odk.collect.forms.FormSource
import org.odk.collect.forms.FormSourceException
import org.odk.collect.forms.FormsRepository
import org.odk.collect.shared.files.FileExt.deleteDirectory
import org.odk.collect.shared.result.Result
import org.odk.collect.shared.result.chain
import org.odk.collect.shared.result.map
import org.odk.collect.shared.result.mapError
import org.odk.collect.shared.result.onError
import org.odk.collect.shared.result.onSuccess
import org.odk.collect.shared.result.runAndCatch
import org.odk.collect.shared.result.toError
import org.odk.collect.shared.result.toSuccess
import org.odk.collect.shared.strings.Md5.getMd5Hash
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.function.Supplier

class ServerFormDownloader(
    private val formSource: FormSource,
    private val formsRepository: FormsRepository,
    private val cacheDir: File,
    private val formsDirPath: String,
    private val formMetadataParser: FormMetadataParser,
    private val clock: Supplier<Long>,
    private val entitiesRepository: EntitiesRepository,
    private val entitySource: EntitySource
) : FormDownloader {

    override fun downloadForm(
        form: ServerFormDetails,
        progressReporter: ProgressReporter?,
        isCancelled: Supplier<Boolean>?,
    ): Result<FormDownload, FormDownloadException> {
        if (form.hash.isNullOrEmpty()) {
            return FormWithNoHash().toError()
        }

        val stateListener = object : OngoingWorkListener {
            override fun progressUpdate(progress: Int) {
                progressReporter?.onDownloadingMediaFile(progress)
            }

            override val isCancelled: Boolean
                get() = isCancelled?.get() ?: false
        }

        val tempDir = File(cacheDir, "download-" + UUID.randomUUID().toString())
        tempDir.mkdirs()
        val tempMediaPath = File(tempDir, "media").absolutePath

        return runAndCatch {
            // get the xml file
            // if we've downloaded a duplicate, this gives us the original file
            val formFileDownload = try {
                downloadXform(form.formName, form.downloadUrl, stateListener, tempDir, formsDirPath)
            } catch (_: InterruptedException) {
                throw DownloadingInterrupted()
            } catch (_: IOException) {
                throw DiskError()
            }

            try {
                // download media files if there are any
                val mediaFilesDownload =
                    if (form.manifest != null && !form.manifest.mediaFiles.isEmpty()) {
                        ServerFormUseCases.downloadMediaFiles(
                            form,
                            formSource,
                            formsRepository,
                            tempMediaPath,
                            tempDir,
                            entitiesRepository,
                            stateListener
                        )
                    } else {
                        MediaFilesDownload(tempMediaPath, false, emptyList())
                    }

                if (stateListener.isCancelled) {
                    throw DownloadingInterrupted()
                }

                when (formFileDownload) {
                    is FormFileDownload.Existing -> {
                        FormDownload.Existing(formFileDownload.form, tempDir, mediaFilesDownload)
                    }

                    is FormFileDownload.New -> {
                        FormDownload.New(
                            formFileDownload.file,
                            formFileDownload.hash,
                            tempDir,
                            mediaFilesDownload
                        )
                    }
                }
            } catch (e: DownloadingInterrupted) {
                Timber.i(e)
                throw DownloadingInterrupted()
            } catch (e: InterruptedException) {
                Timber.i(e)
                throw DownloadingInterrupted()
            } catch (_: IOException) {
                throw DiskError()
            }
        }.mapError {
            when (it) {
                is FormDownloadException -> it
                is FormSourceException -> FormSourceError(it)
                else -> FormSourceError(FormSourceException.FetchError())
            }
        }.onError {
            tempDir.deleteDirectory()
        }
    }

    override fun processForm(formDownload: FormDownload): Result<Any, FormDownloadException> {
        ingestEntityListsFromDownload(
            formDownload.mediaFilesDownload,
            entitiesRepository,
            entitySource,
        )

        return createOrUpdateForm(
            formDownload,
            formDownload.mediaFilesDownload,
            formsDirPath
        ).chain { form ->
            moveMediaFiles(formDownload.mediaFilesDownload.tempMediaPath, form)
                .map { form }
                .mapError { DiskError() }
        }.onSuccess { form ->
            ServerFormUseCases.copySavedFileFromPreviousFormVersion(formsRepository, form)
        }.onSuccess { form ->
            if (formDownload is FormDownload.New) {
                // Account for server returning update with same id/version
                formsRepository.getAllByFormIdAndVersion(form.formId, form.version).forEach {
                    if (it.dbId != form.dbId) {
                        formsRepository.delete(it.dbId)
                    }
                }
            }
        }.onError {
            // Clean up form if we created it
            if (formDownload is FormDownload.New) {
                val form = formsRepository.getOneByMd5Hash(formDownload.hash)
                if (form != null) {
                    formsRepository.delete(form.dbId)
                }
            }
        }.also {
            formDownload.tempDir.deleteDirectory()
        }
    }

    private fun createOrUpdateForm(
        formDownload: FormDownload,
        mediaFilesDownload: MediaFilesDownload,
        formsDirPath: String
    ): Result<Form, FormDownloadException> {
        val entityLists = mediaFilesDownload.entityLists

        return when (formDownload) {
            is FormDownload.Existing -> {
                ServerFormUseCases.updateForm(
                    formDownload,
                    mediaFilesDownload,
                    entitiesRepository,
                    formsRepository,
                    clock.get()
                ).toSuccess()
            }

            is FormDownload.New -> {
                parseFormMetadata(formDownload).chain {
                    if (!isSubmissionOk(it)) {
                        InvalidSubmission().toError()
                    } else {
                        val formFile = File(formsDirPath, formDownload.file.name)
                        FileUtils.copyFile(formDownload.file, formFile)

                        val newForm = saveNewForm(
                            it,
                            formFile,
                            entityLists.isNotEmpty()
                        )

                        newForm.toSuccess()
                    }
                }
            }
        }
    }

    private fun parseFormMetadata(formDownload: FormDownload.New): Result<FormMetadata, FormParsingError> {
        return runAndCatch {
            formMetadataParser.readMetadata(formDownload.file)
        }.mapError {
            FormParsingError(it)
        }
    }

    private fun saveNewForm(
        formMetadata: FormMetadata,
        formFile: File,
        entityAttachmentsDetected: Boolean
    ): Form {
        val formId = formMetadata.id
        val version = formMetadata.version

        val form = Form.Builder()
            .formFilePath(formFile.absolutePath)
            .formMediaPath(FileUtils.constructMediaPath(formFile.absolutePath))
            .displayName(formMetadata.title)
            .version(version)
            .formId(formId)
            .submissionUri(formMetadata.submissionUri)
            .base64RSAPublicKey(formMetadata.base64RsaPublicKey)
            .autoDelete(formMetadata.autoDelete)
            .autoSend(formMetadata.autoSend)
            .geometryXpath(formMetadata.geometryXPath)
            .usesEntities(formMetadata.isEntityForm || entityAttachmentsDetected)
            .build()

        return formsRepository.save(form)
    }

    /**
     * Takes the formName and the URL and attempts to download the specified file. Returns a file
     * object representing the downloaded file.
     */
    @Throws(
        FormSourceException::class,
        IOException::class,
        InterruptedException::class
    )
    private fun downloadXform(
        formName: String,
        url: String,
        stateListener: OngoingWorkListener,
        tempDir: File,
        formsDirPath: String
    ): FormFileDownload {
        val xform = formSource.fetchForm(url)

        val fileName: String = getFormFileName(formName, formsDirPath)
        val tempFormFile = File(tempDir.toString() + File.separator + fileName)
        FileUtils.interuptablyWriteFile(xform, tempFormFile, tempDir, stateListener)

        // we've downloaded the file, and we may have renamed it
        // make sure it's not the same as a file we already have
        val hash = tempFormFile.getMd5Hash()!!
        val form = formsRepository.getOneByMd5Hash(hash)
        if (form != null) {
            // delete the file we just downloaded, because it's a duplicate
            FileUtils.deleteAndReport(tempFormFile)
            return FormFileDownload.Existing(form)
        } else {
            return FormFileDownload.New(tempFormFile, hash)
        }
    }
}

private fun getFormFileName(formName: String, formsDirPath: String): String {
    // File names are limited to 255 bytes, so 200 leaves enough room for any suffixes added to the form name
    val formattedFormName = FormNameUtils.formatFilenameFromFormName(formName, 200)
    var fileName = "$formattedFormName.xml"
    val existingForms = (File(formsDirPath).listFiles() ?: emptyArray()).map { it.name }

    var i = 2
    while (existingForms.contains(fileName)) {
        fileName = formattedFormName + "_" + i + ".xml"
        i++
    }

    return fileName
}

private fun moveMediaFiles(tempMediaPath: String, form: Form): Result<File, IOException> {
    val tempMediaFolder = File(tempMediaPath)
    val formMediaDir = File(form.formMediaPath)
    tempMediaFolder.listFiles()?.forEach { mediaFile ->
        runAndCatch {
            org.apache.commons.io.FileUtils.copyFileToDirectory(mediaFile, formMediaDir)
        }.onError {
            return when (it) {
                is IOException -> it.toError()
                else -> IOException(it).toError()
            }
        }
    }

    return formMediaDir.toSuccess()
}

private fun isSubmissionOk(formMetadata: FormMetadata): Boolean {
    val submission = formMetadata.submissionUri
    return submission == null || isUrlValid(submission)
}

private sealed class FormFileDownload {
    data class New(val file: File, val hash: String) : FormFileDownload()
    data class Existing(val form: Form) : FormFileDownload()
}

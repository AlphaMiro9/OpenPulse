package app.openpulse.data.repository

import app.openpulse.domain.data.model.update.UpdateData
import app.openpulse.domain.repository.UpdateRepository
import app.openpulse.domain.utils.Resource
import app.openpulse.kotlinytmusicscraper.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal class UpdateRepositoryImpl(
    private val youTube: YouTube,
) : UpdateRepository {
    override fun checkForGithubReleaseUpdate(dev: Boolean): Flow<Resource<UpdateData>> =
        flow {
            youTube
                .checkForGithubReleaseUpdate(dev)
                .onSuccess { response ->
                    emit(
                        Resource.Success(
                            UpdateData(
                                // The dev release always has the tag "dev": its name tells the builds apart.
                                tagName = (if (dev) response.name else response.tagName) ?: "",
                                releaseTime = response.publishedAt ?: "",
                                body = response.body ?: "",
                                assets =
                                    response.assets
                                        .orEmpty()
                                        .mapNotNull { a -> a?.name?.let { n -> a.browserDownloadUrl?.let { n to it } } }
                                        .toMap(),
                                htmlUrl = response.htmlUrl ?: "",
                            ),
                        ),
                    )
                }.onFailure { error ->
                    val fromPage =
                        if (dev) {
                            youTube.devReleaseFromPage().getOrNull()?.let { (version, files) -> devReleaseFromPage(version, files) }
                        } else {
                            youTube.latestGithubReleaseFromPage().getOrNull()?.let { (tag, notes) -> releaseFromPage(tag, notes) }
                        }
                    emit(
                        if (fromPage != null) {
                            Resource.Success(fromPage)
                        } else {
                            Resource.Error<UpdateData>(error.localizedMessage ?: "Unknown error")
                        },
                    )
                }
        }.flowOn(Dispatchers.IO)

    private fun devReleaseFromPage(
        version: String,
        files: Map<String, String>,
    ) = UpdateData(
        tagName = "OpenPulse Dev $version",
        releaseTime = "",
        body = "",
        assets = files,
        htmlUrl = "https://github.com/AlphaMiro9/OpenPulse/releases/tag/dev",
    )

    /** The release job always names its files the same way. The macOS file carries a date instead: there the release page opens. */
    private fun releaseFromPage(
        tag: String,
        notes: String,
    ): UpdateData {
        val version = tag.removePrefix("v")
        val files =
            listOf("arm64-v8a", "armeabi-v7a", "x86_64", "universal").map { "OpenPulse-$version-android-$it.apk" } +
                listOf("OpenPulse-$version.msi", "OpenPulse-$version-arm64.msi", "OpenPulse-$version-x86_64.AppImage", "OpenPulse-$version-aarch64.AppImage")
        return UpdateData(
            tagName = tag,
            releaseTime = "",
            body = notes,
            assets = files.associateWith { "https://github.com/AlphaMiro9/OpenPulse/releases/download/$tag/$it" },
            htmlUrl = "https://github.com/AlphaMiro9/OpenPulse/releases/tag/$tag",
        )
    }

    override fun checkForFdroidUpdate(): Flow<Resource<UpdateData>> =
        flow {
            youTube
                .checkForFdroidUpdate()
                .onSuccess { response ->
                    val latestVersion = response.packages.maxBy { it.versionCode }
                    emit(
                        Resource.Success(
                            UpdateData(
                                tagName = latestVersion.versionName,
                                releaseTime = null,
                                body =
                                    $$"""
                                    ### Update via F-Droid, changelogs: 
                                    - https://github.com/AlphaMiro9/OpenPulse/releases
                                    """.trimIndent(),
                            ),
                        ),
                    )
                }.onFailure {
                    emit(Resource.Error<UpdateData>(it.localizedMessage ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun getFdroidSigningKeys(): Flow<Resource<List<String>>> =
        flow {
            youTube
                .getFdroidSigningKeys()
                .onSuccess { emit(Resource.Success(it)) }
                .onFailure { emit(Resource.Error<List<String>>(it.localizedMessage ?: "Unknown error")) }
        }.flowOn(Dispatchers.IO)
}
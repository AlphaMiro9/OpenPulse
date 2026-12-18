package com.maxrave.data.repository

import com.maxrave.domain.data.model.update.UpdateData
import com.maxrave.domain.repository.UpdateRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.data.extension.errorText
import com.maxrave.kotlinytmusicscraper.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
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
                }.onFailure {
                    emit(Resource.Error<UpdateData>(it.errorText ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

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
                    emit(Resource.Error<UpdateData>(it.errorText ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun getFdroidSigningKeys(): Flow<Resource<List<String>>> =
        flow {
            youTube
                .getFdroidSigningKeys()
                .onSuccess { emit(Resource.Success(it)) }
                .onFailure { emit(Resource.Error<List<String>>(it.errorText ?: "Unknown error")) }
        }.flowOn(Dispatchers.IO)
}
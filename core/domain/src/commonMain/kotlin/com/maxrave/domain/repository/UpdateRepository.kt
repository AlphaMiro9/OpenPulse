package com.maxrave.domain.repository

import com.maxrave.domain.data.model.update.UpdateData
import com.maxrave.domain.utils.Resource
import kotlinx.coroutines.flow.Flow

interface UpdateRepository {
    /** With [dev], OpenPulse Dev's newest build; its tagName is then the build's name ("OpenPulse Dev 1.0.6-dev.42"). */
    fun checkForGithubReleaseUpdate(dev: Boolean = false): Flow<Resource<UpdateData>>
    fun checkForFdroidUpdate(): Flow<Resource<UpdateData>>

    fun getFdroidSigningKeys(): Flow<Resource<List<String>>>
}
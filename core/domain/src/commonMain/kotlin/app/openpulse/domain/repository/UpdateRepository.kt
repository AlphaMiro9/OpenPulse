package app.openpulse.domain.repository

import app.openpulse.domain.data.model.update.UpdateData
import app.openpulse.domain.utils.Resource
import kotlinx.coroutines.flow.Flow

interface UpdateRepository {
    /** With [dev], OpenPulse Dev's newest build; its tagName is then the build's name ("OpenPulse Dev 1.0.6-dev.42"). */
    fun checkForGithubReleaseUpdate(dev: Boolean = false): Flow<Resource<UpdateData>>
    fun checkForFdroidUpdate(): Flow<Resource<UpdateData>>

    fun getFdroidSigningKeys(): Flow<Resource<List<String>>>
}
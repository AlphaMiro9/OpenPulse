package app.openpulse.domain.data.model.home

import app.openpulse.domain.data.model.mood.Mood
import app.openpulse.domain.utils.Resource

data class HomeDataCombine(
    val home: Resource<Triple<String?, List<HomeItem>, String?>>,
    val mood: Resource<Mood>,
    val newRelease: Resource<List<HomeItem>>,
)
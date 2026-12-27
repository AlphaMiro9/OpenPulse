package com.maxrave.domain.data.model.home

import com.maxrave.domain.data.model.mood.Mood
import com.maxrave.domain.utils.Resource

data class HomeDataCombine(
    val home: Resource<Triple<String?, List<HomeItem>, String?>>,
    val mood: Resource<Mood>,
    val newRelease: Resource<List<HomeItem>>,
)
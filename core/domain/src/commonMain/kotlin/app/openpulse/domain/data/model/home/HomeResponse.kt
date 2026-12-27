package app.openpulse.domain.data.model.home

import app.openpulse.domain.data.model.home.chart.Chart
import app.openpulse.domain.data.model.mood.Mood
import app.openpulse.domain.utils.Resource

data class HomeResponse(
    val homeItem: Resource<ArrayList<HomeItem>>,
    val exploreMood: Resource<Mood>,
    val exploreChart: Resource<Chart>,
)
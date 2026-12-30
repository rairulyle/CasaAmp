package com.skullpluggery.casaamp.car

import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarItem
import com.skullpluggery.casaamp.core.car.CarTroubleException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/* The car offers its keyboard only while it stands still; on the road the words are spoken. */
internal class CarSearchScreen(private val app: CarApp) : Screen(app.carContext) {
    private var found: List<CarItem>? = null
    private var searching: Job? = null

    private val callback = object : SearchTemplate.SearchCallback {
        override fun onSearchSubmitted(searchText: String) = search(searchText.trim())
    }

    private fun search(query: String) {
        if (query.isEmpty()) return
        searching?.cancel()
        searching = lifecycleScope.launch {
            found = null
            invalidate()
            found = try {
                app.playback.search(query)
            } catch (e: CarTroubleException) {
                app.toast(e.trouble.message)
                emptyList()
            }
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val template = SearchTemplate.Builder(callback).setHeaderAction(Action.BACK).setSearchHint(carContext.getString(R.string.search_placeholder)).setShowKeyboardByDefault(true)
        val items = found
        if (items == null) return template.setLoading(searching?.isActive == true).build()
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.car_nothing_found))
        items.take(app.rowLimit).forEach { list.addItem(app.rowOf(it)) }
        return template.setItemList(list.build()).build()
    }
}

/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.car

import android.content.Intent
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Tab
import androidx.car.app.model.TabContents
import androidx.car.app.model.TabTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.car.carTabs
import com.skullpluggery.casaamp.core.car.outdates
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/* A car closes an app whose screen changes five times without the driver, so what was read anew waits until the driver comes
   to the tab, but for the first few times that the library changed. */
private const val CHANGES_ON_SCREEN = 3

private class CarTab(private val app: CarApp, val node: CarNode.Folder) {
    private var changesLeft = CHANGES_ON_SCREEN
    private var latest: CarList = CarList.Loading
    private var loading: Job? = null
    var shown: CarList = CarList.Loading
        private set

    fun load(onShown: () -> Unit) {
        if (loading?.isActive == true) return
        loading = app.scope.launch {
            val read = app.listOf(node)
            if (read is CarList.Ready || latest !is CarList.Ready) latest = read
            if (shown !is CarList.Ready) {
                shown = latest
                onShown()
            }
        }
    }

    fun catchUp() {
        shown = latest
        changesLeft = CHANGES_ON_SCREEN
    }

    suspend fun follow(onShown: () -> Unit): Unit = followLibrary(app.changes, app.session.state.newConnections(), { it.outdates(node) }) {
        val read = app.listOf(node) as? CarList.Ready ?: return@followLibrary
        latest = read
        if (read == shown || changesLeft == 0) return@followLibrary
        changesLeft--
        shown = read
        onShown()
    }

    fun forget() {
        loading?.cancel()
        latest = CarList.Loading
        shown = CarList.Loading
    }
}

internal class CarTabsScreen(private val app: CarApp) : Screen(app.carContext) {
    private val tabs = carTabs.map { CarTab(app, it) }
    private var active = tabs.first()
    private var covered = false

    private val callback = object : TabTemplate.TabCallback {
        override fun onTabSelected(tabContentId: String) = select(tabContentId)
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (covered) tabs.forEach { it.catchUp() }
                covered = false
                load()
                invalidate()
            }

            override fun onStop(owner: LifecycleOwner) {
                covered = screenManager.top !== this@CarTabsScreen
            }
        })
        lifecycleScope.launch {
            app.session.state.map { it is SessionState.SignedOut }.distinctUntilChanged().drop(1).collect {
                tabs.forEach { it.forget() }
                load()
                invalidate()
            }
        }
    }

    init {
        tabs.forEach { tab -> lifecycleScope.launch { tab.follow { if (tab === active) invalidate() } } }
    }

    private fun load() = tabs.forEach { tab -> tab.load { if (tab === active) invalidate() } }

    private fun reload() {
        active.forget()
        active.load(::invalidate)
        invalidate()
    }

    override fun onGetTemplate(): Template {
        if (app.session.state.value is SessionState.SignedOut) return signedOut()
        val template = TabTemplate.Builder(callback)
        if (active.shown == CarList.Loading) return template.setLoading(true).build()
        tabs.forEach { tab ->
            template.addTab(Tab.Builder().setTitle(carContext.nameOf(tab.node)).setIcon(app.icon(checkNotNull(iconOf(tab.node)))).setContentId(tab.node.id).build())
        }
        val list = app.templateOf(active.shown, header = null, before = listOfNotNull(search().takeIf { active.node == CarNode.Library }), retry = ::reload) {
            app.open(it, carContext.nameOf(active.node))
        }
        return template.setHeaderAction(Action.APP_ICON).setTabContents(TabContents.Builder(list).build()).setActiveTabContentId(active.node.id).build()
    }

    private fun search(): Row = Row.Builder()
        .setTitle(carContext.getString(R.string.nav_search))
        .setImage(app.icon(R.drawable.ic_car_search), Row.IMAGE_TYPE_ICON)
        .setBrowsable(true)
        .setOnClickListener { app.push(CarSearchScreen(app)) }
        .build()

    private fun signedOut(): Template = MessageTemplate.Builder(carContext.getString(CarTrouble.SIGNED_OUT.message))
        .setHeaderAction(Action.APP_ICON)
        .setIcon(app.icon(R.drawable.ic_car_alert))
        .addAction(
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_open_app))
                .setOnClickListener { carContext.startActivity(Intent(carContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .build(),
        )
        .build()

    private fun select(id: String) {
        val next = tabs.firstOrNull { it.node.id == id }?.takeIf { it !== active } ?: return
        active = next
        next.catchUp()
        next.load(::invalidate)
        invalidate()
    }
}

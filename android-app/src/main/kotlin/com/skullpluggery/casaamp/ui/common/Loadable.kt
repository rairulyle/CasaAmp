package com.skullpluggery.casaamp.ui.common

sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data object Failed : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
}

inline fun <T, R> Loadable<T>.map(change: (T) -> R): Loadable<R> = when (this) {
    Loadable.Loading -> Loadable.Loading
    Loadable.Failed -> Loadable.Failed
    is Loadable.Ready -> Loadable.Ready(change(value))
}

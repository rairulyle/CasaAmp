package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.isTogether

/* START begins music or goes on with it; CHANGE is a step, a seek, the order. */
enum class CarAct { START, PAUSE, CHANGE }

/* What an act from the car does to the speakers. */
enum class CarMove {
    GO,

    /* This device leaves its group, which goes on without it, and then does it alone. */
    ALONE,

    /* It leaves its group, which goes on without it: that silences this device and no other. */
    LEAVE,

    /* The others would hear it. */
    REFUSE,
    UNAVAILABLE,
}

/* A car plays on this device, whose sound it takes over, and never starts, changes or stops the music of another speaker:
   nobody at home hears what is chosen on the road. Which speaker the app has selected does not matter, and is left as it is. */
fun carMoveOf(act: CarAct, ownId: String?, players: List<Player>): CarMove {
    val own = players.firstOrNull { it.playerId == ownId && it.available } ?: return CarMove.UNAVAILABLE
    return when {
        !isTogether(own.playerId, players) -> CarMove.GO
        act == CarAct.START -> CarMove.ALONE
        act == CarAct.PAUSE -> CarMove.LEAVE
        else -> CarMove.REFUSE
    }
}

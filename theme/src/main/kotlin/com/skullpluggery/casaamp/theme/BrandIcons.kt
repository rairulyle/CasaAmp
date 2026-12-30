/*
 * The Home Assistant logomark is from src/resources/home-assistant-logo-svg.ts of the Home Assistant frontend
 * (https://github.com/home-assistant/frontend, commit aa0419e7839590f5638b57e01093f5377c0b69c3), Apache License 2.0.
 * Changed for CasaAmp, 2026: only how the path is written, with the flags of its arcs set apart. The mark is a trademark of the Open Home
 * Foundation, which that licence does not cover: it stands only beside the name of the service it is for, whole and in one color.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The marks of services that people sign in with. Drawn in the color of the text beside them. */
object BrandIcons {
    const val VIEWPORT = 24

    const val HOME_ASSISTANT_PATH =
        "m12.151 1.5882c-.3262 0-.6523.1291-.8996.3867l-8.3848 8.7354" +
            "c-.0619.0644-.1223.1368-.1807.2154-.0588.0789-.1151.1638-.1688.2534-.2593.4325-.4552.9749-.5232 1.4555-.0026.018-.0076.0369-.0094.0548-.0121.0987-.0184.1944-.0184.2857" +
            "v8.0124a1.2731 1.2731 0 0 0 1.2731 1.2731h7.8313l-3.4484-3.593a1.7399 1.7399 0 1 1 1.0803 -1.125l2.6847 2.7972" +
            "v-10.248a1.7399 1.7399 0 1 1 1.5276 -0v7.187l2.6702-2.782a1.7399 1.7399 0 1 1 1.0566 1.1505l-3.7269 3.8831" +
            "v2.7299h8.174a1.2471 1.2471 0 0 0 1.2471 -1.2471v-8.0375" +
            "c0-.0912-.0059-.1868-.0184-.2855-.0603-.4935-.2636-1.0617-.5326-1.5105-.0537-.0896-.1101-.1745-.1684-.253-.0588-.079-.1191-.1513-.181-.2158" +
            "l-8.3848-8.7363c-.2473-.2577-.5735-.3866-.8995-.3864"

    val HomeAssistant: ImageVector by lazy {
        ImageVector.Builder("HomeAssistant", VIEWPORT.dp, VIEWPORT.dp, VIEWPORT.toFloat(), VIEWPORT.toFloat())
            .addPath(addPathNodes(HOME_ASSISTANT_PATH), fill = SolidColor(Color.Black))
            .build()
    }
}

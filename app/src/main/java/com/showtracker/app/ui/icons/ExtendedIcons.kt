/*
 * Icon shapes copied from androidx.compose.material:material-icons-extended 1.7.8,
 * Copyright The Android Open Source Project, Apache License 2.0
 * (https://www.apache.org/licenses/LICENSE-2.0).
 */
package com.showtracker.app.ui.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

// The icons this app uses that material-icons-core does not have. Copied rather than taken
// from material-icons-extended, which holds every Material icon in every style: converting
// all of them for a debug build took about twenty minutes on one core. To add another, copy
// its source from that library in the same way.

val Icons.Filled.AutoAwesome: ImageVector by lazy {
    materialIcon(name = "Filled.AutoAwesome") {
        materialPath {
            moveTo(19.0f, 9.0f)
            lineToRelative(1.25f, -2.75f)
            lineTo(23.0f, 5.0f)
            lineToRelative(-2.75f, -1.25f)
            lineTo(19.0f, 1.0f)
            lineToRelative(-1.25f, 2.75f)
            lineTo(15.0f, 5.0f)
            lineToRelative(2.75f, 1.25f)
            lineTo(19.0f, 9.0f)
            close()
            moveTo(11.5f, 9.5f)
            lineTo(9.0f, 4.0f)
            lineTo(6.5f, 9.5f)
            lineTo(1.0f, 12.0f)
            lineToRelative(5.5f, 2.5f)
            lineTo(9.0f, 20.0f)
            lineToRelative(2.5f, -5.5f)
            lineTo(17.0f, 12.0f)
            lineToRelative(-5.5f, -2.5f)
            close()
            moveTo(19.0f, 15.0f)
            lineToRelative(-1.25f, 2.75f)
            lineTo(15.0f, 19.0f)
            lineToRelative(2.75f, 1.25f)
            lineTo(19.0f, 23.0f)
            lineToRelative(1.25f, -2.75f)
            lineTo(23.0f, 19.0f)
            lineToRelative(-2.75f, -1.25f)
            lineTo(19.0f, 15.0f)
            close()
        }
    }
}

val Icons.Filled.ExpandMore: ImageVector by lazy {
    materialIcon(name = "Filled.ExpandMore") {
        materialPath {
            moveTo(16.59f, 8.59f)
            lineTo(12.0f, 13.17f)
            lineTo(7.41f, 8.59f)
            lineTo(6.0f, 10.0f)
            lineToRelative(6.0f, 6.0f)
            lineToRelative(6.0f, -6.0f)
            close()
        }
    }
}

val Icons.Filled.StarBorder: ImageVector by lazy {
    materialIcon(name = "Filled.StarBorder") {
        materialPath {
            moveTo(22.0f, 9.24f)
            lineToRelative(-7.19f, -0.62f)
            lineTo(12.0f, 2.0f)
            lineTo(9.19f, 8.63f)
            lineTo(2.0f, 9.24f)
            lineToRelative(5.46f, 4.73f)
            lineTo(5.82f, 21.0f)
            lineTo(12.0f, 17.27f)
            lineTo(18.18f, 21.0f)
            lineToRelative(-1.63f, -7.03f)
            lineTo(22.0f, 9.24f)
            close()
            moveTo(12.0f, 15.4f)
            lineToRelative(-3.76f, 2.27f)
            lineToRelative(1.0f, -4.28f)
            lineToRelative(-3.32f, -2.88f)
            lineToRelative(4.38f, -0.38f)
            lineTo(12.0f, 6.1f)
            lineToRelative(1.71f, 4.04f)
            lineToRelative(4.38f, 0.38f)
            lineToRelative(-3.32f, 2.88f)
            lineToRelative(1.0f, 4.28f)
            lineTo(12.0f, 15.4f)
            close()
        }
    }
}

val Icons.Filled.Tune: ImageVector by lazy {
    materialIcon(name = "Filled.Tune") {
        materialPath {
            moveTo(3.0f, 17.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(-2.0f)
            lineTo(3.0f, 17.0f)
            close()
            moveTo(3.0f, 5.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(10.0f)
            lineTo(13.0f, 5.0f)
            lineTo(3.0f, 5.0f)
            close()
            moveTo(13.0f, 21.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(-8.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(2.0f)
            close()
            moveTo(7.0f, 9.0f)
            verticalLineToRelative(2.0f)
            lineTo(3.0f, 11.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(2.0f)
            lineTo(9.0f, 9.0f)
            lineTo(7.0f, 9.0f)
            close()
            moveTo(21.0f, 13.0f)
            verticalLineToRelative(-2.0f)
            lineTo(11.0f, 11.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(10.0f)
            close()
            moveTo(15.0f, 9.0f)
            horizontalLineToRelative(2.0f)
            lineTo(17.0f, 7.0f)
            horizontalLineToRelative(4.0f)
            lineTo(21.0f, 5.0f)
            horizontalLineToRelative(-4.0f)
            lineTo(17.0f, 3.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(6.0f)
            close()
        }
    }
}

val Icons.Filled.VideoLibrary: ImageVector by lazy {
    materialIcon(name = "Filled.VideoLibrary") {
        materialPath {
            moveTo(4.0f, 6.0f)
            lineTo(2.0f, 6.0f)
            verticalLineToRelative(14.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(-2.0f)
            lineTo(4.0f, 20.0f)
            lineTo(4.0f, 6.0f)
            close()
            moveTo(20.0f, 2.0f)
            lineTo(8.0f, 2.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(12.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(12.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            lineTo(22.0f, 4.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(12.0f, 14.5f)
            verticalLineToRelative(-9.0f)
            lineToRelative(6.0f, 4.5f)
            lineToRelative(-6.0f, 4.5f)
            close()
        }
    }
}

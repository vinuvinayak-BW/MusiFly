@file:Suppress("DEPRECATION")

package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Lightweight rounded Material glyphs that are not part of `material-icons-core`.
 * Declared in this package (as `Icons.Rounded.<Name>` extension properties) so call sites use
 * the standard `Icons.Rounded.DragHandle` / `Icons.Rounded.Headphones` syntax without pulling
 * in the ~30k-class `material-icons-extended` artifact (which blew up R8 and lint memory).
 */

val Icons.Rounded.DragHandle: ImageVector by lazy {
    materialIcon(name = "Rounded.DragHandle") {
        materialPath {
            listOf(
                9f to 6f, 15f to 6f,
                9f to 12f, 15f to 12f,
                9f to 18f, 15f to 18f
            ).forEach { (cx, cy) ->
                moveTo(cx - 1.6f, cy)
                arcToRelative(1.6f, 1.6f, 0f, true, true, 3.2f, 0f)
                arcToRelative(1.6f, 1.6f, 0f, true, true, -3.2f, 0f)
                close()
            }
        }
    }
}

val Icons.Rounded.DeleteOutline: ImageVector by lazy {
    materialIcon(name = "Rounded.DeleteOutline") {
        materialPath {
            moveTo(6f, 19f)
            curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f)
            horizontalLineTo(16f)
            curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f)
            verticalLineTo(7f)
            horizontalLineTo(6f)
            verticalLineTo(19f)
            close()
            moveTo(8f, 9f)
            horizontalLineTo(16f)
            verticalLineTo(19f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            close()
            moveTo(15.5f, 4f)
            lineTo(14.5f, 3f)
            horizontalLineTo(9.5f)
            lineTo(8.5f, 4f)
            horizontalLineTo(5f)
            verticalLineTo(6f)
            horizontalLineTo(19f)
            verticalLineTo(4f)
            close()
        }
    }
}

val Icons.Rounded.MusicNote: ImageVector by lazy {
    materialIcon(name = "Rounded.MusicNote") {
        materialPath {
            moveTo(12f, 3f)
            verticalLineTo(10.55f)
            curveTo(11.41f, 10.21f, 10.73f, 10f, 10f, 10f)
            curveTo(7.79f, 10f, 6f, 11.79f, 6f, 14f)
            reflectiveCurveTo(7.79f, 18f, 10f, 18f)
            reflectiveCurveTo(14f, 16.21f, 14f, 14f)
            verticalLineTo(7f)
            horizontalLineTo(18f)
            verticalLineTo(3f)
            horizontalLineTo(12f)
            close()
        }
    }
}

val Icons.Rounded.QueueMusic: ImageVector by lazy {
    materialIcon(name = "Rounded.QueueMusic") {
        materialPath {
            moveTo(15f, 6f)
            horizontalLineTo(3f)
            verticalLineTo(8f)
            horizontalLineTo(15f)
            verticalLineTo(6f)
            close()
            moveTo(15f, 10f)
            horizontalLineTo(3f)
            verticalLineTo(12f)
            horizontalLineTo(15f)
            verticalLineTo(10f)
            close()
            moveTo(3f, 16f)
            horizontalLineTo(11f)
            verticalLineTo(14f)
            horizontalLineTo(3f)
            verticalLineTo(16f)
            close()
            moveTo(17f, 6f)
            verticalLineTo(14.18f)
            curveTo(16.69f, 14.07f, 16.35f, 14f, 16f, 14f)
            curveTo(14.34f, 14f, 13f, 15.34f, 13f, 17f)
            reflectiveCurveTo(14.34f, 20f, 16f, 20f)
            reflectiveCurveTo(19f, 18.66f, 19f, 17f)
            verticalLineTo(8f)
            horizontalLineTo(22f)
            verticalLineTo(6f)
            horizontalLineTo(17f)
            close()
        }
    }
}

val Icons.Rounded.Headphones: ImageVector by lazy {
    materialIcon(name = "Rounded.Headphones") {
        materialPath {
            moveTo(12f, 3f)
            curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
            verticalLineTo(19f)
            curveTo(3f, 20.66f, 4.34f, 22f, 6f, 22f)
            horizontalLineTo(9f)
            verticalLineTo(14f)
            horizontalLineTo(5f)
            verticalLineTo(12f)
            curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f)
            reflectiveCurveTo(19f, 8.13f, 19f, 12f)
            verticalLineTo(14f)
            horizontalLineTo(15f)
            verticalLineTo(22f)
            horizontalLineTo(18f)
            curveTo(19.66f, 22f, 21f, 20.66f, 21f, 19f)
            verticalLineTo(12f)
            curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f)
            close()
        }
    }
}

val Icons.Rounded.NightlightRound: ImageVector by lazy {
    materialIcon(name = "Rounded.NightlightRound") {
        materialPath {
            moveTo(12.34f, 2.02f)
            curveTo(6.59f, 1.82f, 2f, 6.42f, 2f, 12f)
            curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
            curveTo(15.71f, 22f, 18.93f, 19.98f, 20.66f, 16.98f)
            curveTo(13.15f, 16.73f, 8.57f, 8.55f, 12.34f, 2.02f)
            close()
        }
    }
}

val Icons.Rounded.DirectionsCar: ImageVector by lazy {
    materialIcon(name = "Rounded.DirectionsCar") {
        materialPath {
            moveTo(18.92f, 6.01f)
            curveTo(18.72f, 5.42f, 18.16f, 5f, 17.5f, 5f)
            horizontalLineTo(6.5f)
            curveTo(5.84f, 5f, 5.29f, 5.42f, 5.08f, 6.01f)
            lineTo(3f, 12f)
            verticalLineTo(20f)
            curveTo(3f, 20.55f, 3.45f, 21f, 4f, 21f)
            horizontalLineTo(5f)
            curveTo(5.55f, 21f, 6f, 20.55f, 6f, 20f)
            verticalLineTo(19f)
            horizontalLineTo(18f)
            verticalLineTo(20f)
            curveTo(18f, 20.55f, 18.45f, 21f, 19f, 21f)
            horizontalLineTo(20f)
            curveTo(20.55f, 21f, 21f, 20.55f, 21f, 20f)
            verticalLineTo(12f)
            lineTo(18.92f, 6.01f)
            close()
            moveTo(6.5f, 16f)
            curveTo(5.67f, 16f, 5f, 15.33f, 5f, 14.5f)
            reflectiveCurveTo(5.67f, 13f, 6.5f, 13f)
            reflectiveCurveTo(8f, 13.67f, 8f, 14.5f)
            reflectiveCurveTo(7.33f, 16f, 6.5f, 16f)
            close()
            moveTo(17.5f, 16f)
            curveTo(16.67f, 16f, 16f, 15.33f, 16f, 14.5f)
            reflectiveCurveTo(16.67f, 13f, 17.5f, 13f)
            reflectiveCurveTo(19f, 13.67f, 19f, 14.5f)
            reflectiveCurveTo(18.33f, 16f, 17.5f, 16f)
            close()
            moveTo(5f, 11f)
            lineTo(6.5f, 6.5f)
            horizontalLineTo(17.5f)
            lineTo(19f, 11f)
            horizontalLineTo(5f)
            close()
        }
    }
}

val Icons.Rounded.PhotoCamera: ImageVector by lazy {
    materialIcon(name = "Rounded.PhotoCamera") {
        materialPath {
            moveTo(9f, 2f)
            lineTo(7.17f, 4f)
            horizontalLineTo(4f)
            curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
            verticalLineTo(18f)
            curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
            horizontalLineTo(20f)
            curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
            verticalLineTo(6f)
            curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f)
            horizontalLineTo(16.83f)
            lineTo(15f, 2f)
            horizontalLineTo(9f)
            close()
            moveTo(12f, 17f)
            curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f)
            reflectiveCurveTo(9.24f, 7f, 12f, 7f)
            reflectiveCurveTo(17f, 9.24f, 17f, 12f)
            reflectiveCurveTo(14.76f, 17f, 12f, 17f)
            close()
            moveTo(12f, 15.2f)
            curveTo(13.77f, 15.2f, 15.2f, 13.77f, 15.2f, 12f)
            reflectiveCurveTo(13.77f, 8.8f, 12f, 8.8f)
            reflectiveCurveTo(8.8f, 10.23f, 8.8f, 12f)
            reflectiveCurveTo(10.23f, 15.2f, 12f, 15.2f)
            close()
        }
    }
}

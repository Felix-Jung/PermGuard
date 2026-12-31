package com.permguard.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermCategory

/**
 * Hand-crafted 24dp precision-stroke vector iconography for PermGuard 2.0.
 * Zero dependency on material-icons-extended to keep release APK ultra-lightweight.
 */
object PermIcons {

    private fun strokeIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

    private fun ImageVector.Builder.strokePath(
        strokeWidth: Float = 1.85f,
        pathBuilder: PathBuilder.() -> Unit
    ) {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = pathBuilder
        )
    }

    val ShieldCheck: ImageVector by lazy {
        strokeIcon("ShieldCheck") {
            strokePath {
                moveTo(12f, 2.5f)
                lineTo(19.5f, 5.5f)
                verticalLineTo(11.3f)
                curveTo(19.5f, 16.2f, 16.3f, 19.9f, 12f, 21.5f)
                curveTo(7.7f, 19.9f, 4.5f, 16.2f, 4.5f, 11.3f)
                verticalLineTo(5.5f)
                close()
            }
            strokePath {
                moveTo(8.8f, 12.1f)
                lineTo(11f, 14.3f)
                lineTo(15.4f, 9.7f)
            }
        }
    }

    val ShieldAlert: ImageVector by lazy {
        strokeIcon("ShieldAlert") {
            strokePath {
                moveTo(12f, 2.5f)
                lineTo(19.5f, 5.5f)
                verticalLineTo(11.3f)
                curveTo(19.5f, 16.2f, 16.3f, 19.9f, 12f, 21.5f)
                curveTo(7.7f, 19.9f, 4.5f, 16.2f, 4.5f, 11.3f)
                verticalLineTo(5.5f)
                close()
            }
            strokePath {
                moveTo(12f, 8.2f)
                verticalLineTo(12.6f)
            }
            strokePath(strokeWidth = 2.2f) {
                moveTo(12f, 15.8f)
                lineTo(12.01f, 15.8f)
            }
        }
    }

    val AppGrid: ImageVector by lazy {
        strokeIcon("AppGrid") {
            // Top-left rounded square
            strokePath {
                moveTo(4f, 5.5f)
                curveTo(4f, 4.67f, 4.67f, 4f, 5.5f, 4f)
                horizontalLineTo(9f)
                curveTo(9.83f, 4f, 10.5f, 4.67f, 10.5f, 5.5f)
                verticalLineTo(9f)
                curveTo(10.5f, 9.83f, 9.83f, 10.5f, 9f, 10.5f)
                horizontalLineTo(5.5f)
                curveTo(4.67f, 10.5f, 4f, 9.83f, 4f, 9f)
                close()
            }
            // Top-right rounded square
            strokePath {
                moveTo(13.5f, 5.5f)
                curveTo(13.5f, 4.67f, 14.17f, 4f, 15f, 4f)
                horizontalLineTo(18.5f)
                curveTo(19.33f, 4f, 20f, 4.67f, 20f, 5.5f)
                verticalLineTo(9f)
                curveTo(20f, 9.83f, 19.33f, 10.5f, 18.5f, 10.5f)
                horizontalLineTo(15f)
                curveTo(14.17f, 10.5f, 13.5f, 9.83f, 13.5f, 9f)
                close()
            }
            // Bottom-left rounded square
            strokePath {
                moveTo(4f, 15f)
                curveTo(4f, 14.17f, 4.67f, 13.5f, 5.5f, 13.5f)
                horizontalLineTo(9f)
                curveTo(9.83f, 13.5f, 10.5f, 14.17f, 10.5f, 15f)
                verticalLineTo(18.5f)
                curveTo(10.5f, 19.33f, 9.83f, 20f, 9f, 20f)
                horizontalLineTo(5.5f)
                curveTo(4.67f, 20f, 4f, 19.33f, 4f, 18.5f)
                close()
            }
            // Bottom-right rounded square
            strokePath {
                moveTo(13.5f, 15f)
                curveTo(13.5f, 14.17f, 14.17f, 13.5f, 15f, 13.5f)
                horizontalLineTo(18.5f)
                curveTo(19.33f, 13.5f, 20f, 14.17f, 20f, 15f)
                verticalLineTo(18.5f)
                curveTo(20f, 19.33f, 19.33f, 20f, 18.5f, 20f)
                horizontalLineTo(15f)
                curveTo(14.17f, 20f, 13.5f, 19.33f, 13.5f, 18.5f)
                close()
            }
        }
    }

    val Layers: ImageVector by lazy {
        strokeIcon("Layers") {
            strokePath {
                moveTo(12f, 3.2f)
                lineTo(20.5f, 7.6f)
                lineTo(12f, 12f)
                lineTo(3.5f, 7.6f)
                close()
            }
            strokePath {
                moveTo(3.5f, 12.2f)
                lineTo(12f, 16.6f)
                lineTo(20.5f, 12.2f)
            }
            strokePath {
                moveTo(3.5f, 16.4f)
                lineTo(12f, 20.8f)
                lineTo(20.5f, 16.4f)
            }
        }
    }

    val ActivityPulse: ImageVector by lazy {
        strokeIcon("ActivityPulse") {
            strokePath {
                moveTo(2.5f, 12.5f)
                horizontalLineTo(6.2f)
                lineTo(8.7f, 5.2f)
                lineTo(13.1f, 19f)
                lineTo(15.8f, 10.2f)
                lineTo(17.7f, 12.5f)
                horizontalLineTo(21.5f)
            }
        }
    }

    val ClipboardOff: ImageVector by lazy {
        strokeIcon("ClipboardOff") {
            strokePath {
                moveTo(9f, 4.5f)
                horizontalLineTo(15f)
                curveTo(15.55f, 4.5f, 16f, 4.95f, 16f, 5.5f)
                verticalLineTo(6.5f)
                curveTo(16f, 7.05f, 15.55f, 7.5f, 15f, 7.5f)
                horizontalLineTo(9f)
                curveTo(8.45f, 7.5f, 8f, 7.05f, 8f, 6.5f)
                verticalLineTo(5.5f)
                curveTo(8f, 4.95f, 8.45f, 4.5f, 9f, 4.5f)
                close()
            }
            strokePath {
                moveTo(16f, 6f)
                horizontalLineTo(17.5f)
                curveTo(18.6f, 6f, 19.5f, 6.9f, 19.5f, 8f)
                verticalLineTo(14.5f)
            }
            strokePath {
                moveTo(18.5f, 19.6f)
                curveTo(18.2f, 19.85f, 17.86f, 20f, 17.5f, 20f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 20f, 4.5f, 19.1f, 4.5f, 18f)
                verticalLineTo(8f)
                curveTo(4.5f, 7.2f, 4.95f, 6.5f, 5.65f, 6.2f)
            }
            strokePath {
                moveTo(3f, 3f)
                lineTo(21f, 21f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        strokeIcon("EyeOff") {
            strokePath {
                moveTo(9.88f, 9.88f)
                arcTo(3f, 3f, 0f, false, false, 14.12f, 14.12f)
            }
            strokePath {
                moveTo(10.73f, 5.08f)
                curveTo(11.15f, 5.03f, 11.57f, 5f, 12f, 5f)
                curveTo(17.2f, 5f, 20.6f, 9.2f, 21.5f, 12f)
                curveTo(21.05f, 13.4f, 20.1f, 15.1f, 18.65f, 16.45f)
            }
            strokePath {
                moveTo(15.6f, 18.18f)
                curveTo(14.5f, 18.7f, 13.3f, 19f, 12f, 19f)
                curveTo(6.8f, 19f, 3.4f, 14.8f, 2.5f, 12f)
                curveTo(3.15f, 9.95f, 4.75f, 7.65f, 7.1f, 6.35f)
            }
            strokePath {
                moveTo(3f, 3f)
                lineTo(21f, 21f)
            }
        }
    }

    val LocationPin: ImageVector by lazy {
        strokeIcon("LocationPin") {
            strokePath {
                moveTo(12f, 21f)
                curveTo(12f, 21f, 18.5f, 15.4f, 18.5f, 10.2f)
                curveTo(18.5f, 6.5f, 15.6f, 3.5f, 12f, 3.5f)
                curveTo(8.4f, 3.5f, 5.5f, 6.5f, 5.5f, 10.2f)
                curveTo(5.5f, 15.4f, 12f, 21f, 12f, 21f)
                close()
            }
            strokePath {
                moveTo(12f, 7.5f)
                arcTo(2.7f, 2.7f, 0f, true, false, 12f, 12.9f)
                arcTo(2.7f, 2.7f, 0f, true, false, 12f, 7.5f)
                close()
            }
        }
    }

    val Camera: ImageVector by lazy {
        strokeIcon("Camera") {
            strokePath {
                moveTo(4f, 7.5f)
                horizontalLineTo(7f)
                lineTo(8.7f, 5f)
                horizontalLineTo(15.3f)
                lineTo(17f, 7.5f)
                horizontalLineTo(20f)
                curveTo(20.83f, 7.5f, 21.5f, 8.17f, 21.5f, 9f)
                verticalLineTo(18f)
                curveTo(21.5f, 18.83f, 20.83f, 19.5f, 20f, 19.5f)
                horizontalLineTo(4f)
                curveTo(3.17f, 19.5f, 2.5f, 18.83f, 2.5f, 18f)
                verticalLineTo(9f)
                curveTo(2.5f, 8.17f, 3.17f, 7.5f, 4f, 7.5f)
                close()
            }
            strokePath {
                moveTo(12f, 10f)
                arcTo(3.4f, 3.4f, 0f, true, false, 12f, 16.8f)
                arcTo(3.4f, 3.4f, 0f, true, false, 12f, 10f)
                close()
            }
        }
    }

    val Mic: ImageVector by lazy {
        strokeIcon("Mic") {
            strokePath {
                moveTo(12f, 3f)
                curveTo(10.34f, 3f, 9f, 4.34f, 9f, 6f)
                verticalLineTo(11.5f)
                curveTo(9f, 13.16f, 10.34f, 14.5f, 12f, 14.5f)
                curveTo(13.66f, 14.5f, 15f, 13.16f, 15f, 11.5f)
                verticalLineTo(6f)
                curveTo(15f, 4.34f, 13.66f, 3f, 12f, 3f)
                close()
            }
            strokePath {
                moveTo(6f, 11f)
                curveTo(6f, 14.31f, 8.69f, 17f, 12f, 17f)
                curveTo(15.31f, 17f, 18f, 14.31f, 18f, 11f)
            }
            strokePath {
                moveTo(12f, 17f)
                verticalLineTo(21f)
                moveTo(9f, 21f)
                horizontalLineTo(15f)
            }
        }
    }

    val FolderLock: ImageVector by lazy {
        strokeIcon("FolderLock") {
            strokePath {
                moveTo(10.5f, 19.5f)
                horizontalLineTo(4.5f)
                curveTo(3.4f, 19.5f, 2.5f, 18.6f, 2.5f, 17.5f)
                verticalLineTo(6.5f)
                curveTo(2.5f, 5.4f, 3.4f, 4.5f, 4.5f, 4.5f)
                horizontalLineTo(9.2f)
                lineTo(11f, 7f)
                horizontalLineTo(19.5f)
                curveTo(20.6f, 7f, 21.5f, 7.9f, 21.5f, 9f)
                verticalLineTo(10.5f)
            }
            strokePath {
                moveTo(14.5f, 15.2f)
                horizontalLineTo(20.5f)
                curveTo(21.05f, 15.2f, 21.5f, 15.65f, 21.5f, 16.2f)
                verticalLineTo(19.5f)
                curveTo(21.5f, 20.05f, 21.05f, 20.5f, 20.5f, 20.5f)
                horizontalLineTo(14.5f)
                curveTo(13.95f, 20.5f, 13.5f, 20.05f, 13.5f, 19.5f)
                verticalLineTo(16.2f)
                curveTo(13.5f, 15.65f, 13.95f, 15.2f, 14.5f, 15.2f)
                close()
            }
            strokePath {
                moveTo(15.3f, 15.2f)
                verticalLineTo(13.6f)
                curveTo(15.3f, 12.4f, 16.25f, 11.5f, 17.5f, 11.5f)
                curveTo(18.75f, 11.5f, 19.7f, 12.4f, 19.7f, 13.6f)
                verticalLineTo(15.2f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        strokeIcon("Tune") {
            strokePath {
                moveTo(4f, 7f)
                horizontalLineTo(11f)
                moveTo(15f, 7f)
                horizontalLineTo(20f)
                moveTo(4f, 17f)
                horizontalLineTo(8f)
                moveTo(12f, 17f)
                horizontalLineTo(20f)
                moveTo(13f, 5f)
                arcTo(2f, 2f, 0f, true, false, 13f, 9f)
                arcTo(2f, 2f, 0f, true, false, 13f, 5f)
                moveTo(10f, 15f)
                arcTo(2f, 2f, 0f, true, false, 10f, 19f)
                arcTo(2f, 2f, 0f, true, false, 10f, 15f)
            }
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            strokePath {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, false, 11f, 18f)
                arcTo(7f, 7f, 0f, true, false, 11f, 4f)
                close()
            }
            strokePath {
                moveTo(16.2f, 16.2f)
                lineTo(20.5f, 20.5f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            strokePath {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        strokeIcon("Refresh") {
            strokePath {
                moveTo(20f, 11.5f)
                curveTo(19.7f, 7.3f, 16.2f, 4f, 12f, 4f)
                curveTo(8.9f, 4f, 6.2f, 5.8f, 4.9f, 8.4f)
            }
            strokePath {
                moveTo(4f, 12.5f)
                curveTo(4.3f, 16.7f, 7.8f, 20f, 12f, 20f)
                curveTo(15.1f, 20f, 17.8f, 18.2f, 19.1f, 15.6f)
            }
            strokePath {
                moveTo(16.5f, 8.5f)
                horizontalLineTo(20.2f)
                verticalLineTo(4.8f)
            }
            strokePath {
                moveTo(7.5f, 15.5f)
                horizontalLineTo(3.8f)
                verticalLineTo(19.2f)
            }
        }
    }

    val Sync: ImageVector by lazy {
        strokeIcon("Sync") {
            strokePath {
                moveTo(4.5f, 9f)
                horizontalLineTo(19.5f)
                lineTo(15.5f, 5f)
            }
            strokePath {
                moveTo(19.5f, 15f)
                horizontalLineTo(4.5f)
                lineTo(8.5f, 19f)
            }
        }
    }

    val Back: ImageVector by lazy {
        strokeIcon("Back") {
            strokePath {
                moveTo(15f, 5.5f)
                lineTo(8.5f, 12f)
                lineTo(15f, 18.5f)
            }
        }
    }

    val Add: ImageVector by lazy {
        strokeIcon("Add") {
            strokePath {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        strokeIcon("Edit") {
            strokePath {
                moveTo(15.8f, 4.2f)
                lineTo(19.8f, 8.2f)
                lineTo(8.5f, 19.5f)
                horizontalLineTo(4.5f)
                verticalLineTo(15.5f)
                close()
            }
            strokePath {
                moveTo(13.5f, 6.5f)
                lineTo(17.5f, 10.5f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            strokePath {
                moveTo(4f, 7f)
                horizontalLineTo(20f)
                moveTo(9.5f, 4f)
                horizontalLineTo(14.5f)
                moveTo(6.5f, 7f)
                lineTo(7.5f, 19f)
                curveTo(7.6f, 19.85f, 8.3f, 20.5f, 9.15f, 20.5f)
                horizontalLineTo(14.85f)
                curveTo(15.7f, 20.5f, 16.4f, 19.85f, 16.5f, 19f)
                lineTo(17.5f, 7f)
            }
            strokePath {
                moveTo(10.3f, 11f)
                verticalLineTo(16.5f)
                moveTo(13.7f, 11f)
                verticalLineTo(16.5f)
            }
        }
    }

    val Share: ImageVector by lazy {
        strokeIcon("Share") {
            strokePath {
                moveTo(12f, 15f)
                verticalLineTo(4f)
                moveTo(8f, 8f)
                lineTo(12f, 4f)
                lineTo(16f, 8f)
            }
            strokePath {
                moveTo(4.5f, 13.5f)
                verticalLineTo(18f)
                curveTo(4.5f, 19.1f, 5.4f, 20f, 6.5f, 20f)
                horizontalLineTo(17.5f)
                curveTo(18.6f, 20f, 19.5f, 19.1f, 19.5f, 18f)
                verticalLineTo(13.5f)
            }
        }
    }

    val Import: ImageVector by lazy {
        strokeIcon("Import") {
            strokePath {
                moveTo(12f, 4f)
                verticalLineTo(15f)
                moveTo(8f, 11f)
                lineTo(12f, 15f)
                lineTo(16f, 11f)
            }
            strokePath {
                moveTo(4.5f, 13.5f)
                verticalLineTo(18f)
                curveTo(4.5f, 19.1f, 5.4f, 20f, 6.5f, 20f)
                horizontalLineTo(17.5f)
                curveTo(18.6f, 20f, 19.5f, 19.1f, 19.5f, 18f)
                verticalLineTo(13.5f)
            }
        }
    }

    val Filter: ImageVector by lazy {
        strokeIcon("Filter") {
            strokePath {
                moveTo(4f, 6.5f)
                horizontalLineTo(20f)
                moveTo(7f, 12f)
                horizontalLineTo(17f)
                moveTo(10f, 17.5f)
                horizontalLineTo(14f)
            }
        }
    }

    val Ghost: ImageVector by lazy {
        strokeIcon("Ghost") {
            strokePath {
                moveTo(5.5f, 20f)
                verticalLineTo(10.5f)
                curveTo(5.5f, 6.6f, 8.4f, 3.5f, 12f, 3.5f)
                curveTo(15.6f, 3.5f, 18.5f, 6.6f, 18.5f, 10.5f)
                verticalLineTo(20f)
                lineTo(16f, 18f)
                lineTo(14f, 20f)
                lineTo(12f, 18f)
                lineTo(10f, 20f)
                lineTo(8f, 18f)
                close()
            }
            strokePath(strokeWidth = 2.1f) {
                moveTo(9.8f, 10.5f)
                lineTo(9.81f, 10.5f)
                moveTo(14.2f, 10.5f)
                lineTo(14.21f, 10.5f)
            }
        }
    }

    val Fingerprint: ImageVector by lazy {
        strokeIcon("Fingerprint") {
            strokePath {
                moveTo(5.5f, 11.5f)
                curveTo(5.5f, 7.6f, 8.4f, 4.5f, 12f, 4.5f)
                curveTo(15.6f, 4.5f, 18.5f, 7.6f, 18.5f, 11.5f)
                curveTo(18.5f, 14.8f, 17.7f, 17.4f, 16.5f, 19.3f)
            }
            strokePath {
                moveTo(8.5f, 19.2f)
                curveTo(8.1f, 16.9f, 8.2f, 14.3f, 8.5f, 11.5f)
                curveTo(8.7f, 9.4f, 10.2f, 7.8f, 12f, 7.8f)
                curveTo(13.8f, 7.8f, 15.3f, 9.4f, 15.4f, 11.5f)
                curveTo(15.5f, 14.5f, 14.8f, 17.2f, 13.7f, 19.7f)
            }
            strokePath {
                moveTo(12f, 11.2f)
                curveTo(12f, 14.3f, 11.6f, 17.2f, 10.8f, 19.8f)
            }
            strokePath {
                moveTo(5.6f, 15.4f)
                curveTo(5.7f, 16.7f, 6f, 18f, 6.4f, 19f)
            }
        }
    }

    val Bolt: ImageVector by lazy {
        strokeIcon("Bolt") {
            strokePath {
                moveTo(13.2f, 3f)
                lineTo(5.8f, 13.2f)
                horizontalLineTo(11.6f)
                lineTo(10.8f, 21f)
                lineTo(18.2f, 10.8f)
                horizontalLineTo(12.4f)
                close()
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            strokePath {
                moveTo(5.5f, 12.5f)
                lineTo(9.8f, 16.8f)
                lineTo(18.8f, 7.5f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            strokePath {
                moveTo(9.5f, 6f)
                lineTo(15.5f, 12f)
                lineTo(9.5f, 18f)
            }
        }
    }

    val Reset: ImageVector by lazy {
        strokeIcon("Reset") {
            strokePath {
                moveTo(4.5f, 9.5f)
                horizontalLineTo(9f)
                verticalLineTo(5f)
            }
            strokePath {
                moveTo(5.2f, 9.3f)
                curveTo(6.4f, 6.2f, 9.4f, 4.2f, 12.8f, 4.5f)
                curveTo(16.9f, 4.9f, 20f, 8.5f, 19.6f, 12.7f)
                curveTo(19.2f, 16.8f, 15.6f, 19.9f, 11.4f, 19.5f)
                curveTo(8.5f, 19.2f, 6.1f, 17.3f, 5.1f, 14.8f)
            }
        }
    }

    val ListCheck: ImageVector by lazy {
        strokeIcon("ListCheck") {
            strokePath {
                moveTo(10.5f, 6.5f)
                horizontalLineTo(20f)
                moveTo(10.5f, 12f)
                horizontalLineTo(20f)
                moveTo(10.5f, 17.5f)
                horizontalLineTo(20f)
            }
            strokePath {
                moveTo(4f, 6.5f)
                lineTo(5.5f, 8f)
                lineTo(8f, 5.2f)
                moveTo(4f, 12f)
                lineTo(5.5f, 13.5f)
                lineTo(8f, 10.7f)
                moveTo(4f, 17.5f)
                lineTo(5.5f, 19f)
                lineTo(8f, 16.2f)
            }
        }
    }

    // Additional domain icons for rich per-permission visual clarity
    val Contacts: ImageVector by lazy {
        strokeIcon("Contacts") {
            strokePath {
                moveTo(12f, 6f)
                arcTo(3.2f, 3.2f, 0f, true, false, 12f, 12.4f)
                arcTo(3.2f, 3.2f, 0f, true, false, 12f, 6f)
                close()
            }
            strokePath {
                moveTo(5.5f, 19.5f)
                curveTo(6.2f, 16.4f, 8.8f, 14.5f, 12f, 14.5f)
                curveTo(15.2f, 14.5f, 17.8f, 16.4f, 18.5f, 19.5f)
            }
        }
    }

    val Phone: ImageVector by lazy {
        strokeIcon("Phone") {
            strokePath {
                moveTo(6.5f, 4.5f)
                horizontalLineTo(9.8f)
                lineTo(11f, 8.5f)
                lineTo(8.8f, 10f)
                curveTo(9.8f, 12.3f, 11.7f, 14.2f, 14f, 15.2f)
                lineTo(15.5f, 13f)
                lineTo(19.5f, 14.2f)
                verticalLineTo(17.5f)
                curveTo(19.5f, 18.6f, 18.6f, 19.5f, 17.5f, 19.5f)
                curveTo(10.3f, 19.1f, 4.9f, 13.7f, 4.5f, 6.5f)
                curveTo(4.5f, 5.4f, 5.4f, 4.5f, 6.5f, 4.5f)
                close()
            }
        }
    }

    val Message: ImageVector by lazy {
        strokeIcon("Message") {
            strokePath {
                moveTo(4.5f, 6.5f)
                curveTo(4.5f, 5.4f, 5.4f, 4.5f, 6.5f, 4.5f)
                horizontalLineTo(17.5f)
                curveTo(18.6f, 4.5f, 19.5f, 5.4f, 19.5f, 6.5f)
                verticalLineTo(14.5f)
                curveTo(19.5f, 15.6f, 18.6f, 16.5f, 17.5f, 16.5f)
                horizontalLineTo(9.5f)
                lineTo(5.2f, 19.8f)
                verticalLineTo(16.5f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 16.5f, 4.5f, 15.6f, 4.5f, 14.5f)
                close()
            }
            strokePath {
                moveTo(8.5f, 9.2f)
                horizontalLineTo(15.5f)
                moveTo(8.5f, 12.4f)
                horizontalLineTo(13f)
            }
        }
    }

    val Calendar: ImageVector by lazy {
        strokeIcon("Calendar") {
            strokePath {
                moveTo(4.5f, 7.5f)
                curveTo(4.5f, 6.4f, 5.4f, 5.5f, 6.5f, 5.5f)
                horizontalLineTo(17.5f)
                curveTo(18.6f, 5.5f, 19.5f, 6.4f, 19.5f, 7.5f)
                verticalLineTo(18f)
                curveTo(19.5f, 19.1f, 18.6f, 20f, 17.5f, 20f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 20f, 4.5f, 19.1f, 4.5f, 18f)
                close()
            }
            strokePath {
                moveTo(8.5f, 3.5f)
                verticalLineTo(6.5f)
                moveTo(15.5f, 3.5f)
                verticalLineTo(6.5f)
                moveTo(4.5f, 10f)
                horizontalLineTo(19.5f)
            }
        }
    }

    val Bell: ImageVector by lazy {
        strokeIcon("Bell") {
            strokePath {
                moveTo(6.5f, 15.5f)
                verticalLineTo(10.5f)
                curveTo(6.5f, 7.4f, 8.9f, 5f, 12f, 5f)
                curveTo(15.1f, 5f, 17.5f, 7.4f, 17.5f, 10.5f)
                verticalLineTo(15.5f)
                lineTo(19.5f, 17.5f)
                horizontalLineTo(4.5f)
                close()
            }
            strokePath {
                moveTo(10f, 19.5f)
                curveTo(10.5f, 20.3f, 11.2f, 20.7f, 12f, 20.7f)
                curveTo(12.8f, 20.7f, 13.5f, 20.3f, 14f, 19.5f)
            }
        }
    }

    val Bluetooth: ImageVector by lazy {
        strokeIcon("Bluetooth") {
            strokePath {
                moveTo(7f, 7.5f)
                lineTo(16.8f, 16.5f)
                lineTo(12f, 20.5f)
                verticalLineTo(3.5f)
                lineTo(16.8f, 7.5f)
                lineTo(7f, 16.5f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            strokePath {
                moveTo(9f, 8.5f)
                horizontalLineTo(18f)
                curveTo(18.83f, 8.5f, 19.5f, 9.17f, 19.5f, 10f)
                verticalLineTo(19f)
                curveTo(19.5f, 19.83f, 18.83f, 20.5f, 18f, 20.5f)
                horizontalLineTo(9f)
                curveTo(8.17f, 20.5f, 7.5f, 19.83f, 7.5f, 19f)
                verticalLineTo(10f)
                curveTo(7.5f, 9.17f, 8.17f, 8.5f, 9f, 8.5f)
                close()
            }
            strokePath {
                moveTo(5.5f, 15.5f)
                horizontalLineTo(5f)
                curveTo(4.17f, 15.5f, 3.5f, 14.83f, 3.5f, 14f)
                verticalLineTo(5f)
                curveTo(3.5f, 4.17f, 4.17f, 3.5f, 5f, 3.5f)
                horizontalLineTo(14f)
                curveTo(14.83f, 3.5f, 15.5f, 4.17f, 15.5f, 5f)
                verticalLineTo(5.5f)
            }
        }
    }

    val MotionSensor: ImageVector by lazy {
        strokeIcon("MotionSensor") {
            // Precision tilted handset silhouette (-18° around center)
            strokePath {
                moveTo(8.15f, 7.26f)
                lineTo(12.33f, 5.90f)
                quadTo(13.57f, 5.50f, 13.97f, 6.74f)
                lineTo(16.69f, 15.10f)
                quadTo(17.09f, 16.34f, 15.85f, 16.74f)
                lineTo(11.67f, 18.10f)
                quadTo(10.43f, 18.50f, 10.03f, 17.26f)
                lineTo(7.31f, 8.90f)
                quadTo(6.91f, 7.66f, 8.15f, 7.26f)
                close()
            }
            // Symmetric gyroscope / motion orbit arcs
            strokePath {
                moveTo(17.2f, 4.6f)
                curveTo(19.3f, 6.0f, 20.5f, 8.2f, 20.4f, 10.7f)
            }
            strokePath {
                moveTo(6.8f, 19.4f)
                curveTo(4.7f, 18.0f, 3.5f, 15.8f, 3.6f, 13.3f)
            }
            // Center gravity / gyroscope axis pivot dot
            strokePath(strokeWidth = 2.3f) {
                moveTo(12f, 12f)
                lineTo(12.01f, 12f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            // Precision 6-tooth rounded Settings gear with circular root valleys
            strokePath {
                moveTo(9.90f, 5.53f)
                lineTo(10.26f, 3.07f)
                lineTo(13.74f, 3.07f)
                lineTo(14.10f, 5.53f)
                arcTo(6.8f, 6.8f, 0f, false, true, 16.55f, 6.95f)
                lineTo(18.87f, 6.03f)
                lineTo(20.60f, 9.04f)
                lineTo(18.65f, 10.59f)
                arcTo(6.8f, 6.8f, 0f, false, true, 18.65f, 13.41f)
                lineTo(20.60f, 14.96f)
                lineTo(18.87f, 17.97f)
                lineTo(16.55f, 17.05f)
                arcTo(6.8f, 6.8f, 0f, false, true, 14.10f, 18.47f)
                lineTo(13.74f, 20.93f)
                lineTo(10.26f, 20.93f)
                lineTo(9.90f, 18.47f)
                arcTo(6.8f, 6.8f, 0f, false, true, 7.45f, 17.05f)
                lineTo(5.13f, 17.97f)
                lineTo(3.40f, 14.96f)
                lineTo(5.35f, 13.41f)
                arcTo(6.8f, 6.8f, 0f, false, true, 5.35f, 10.59f)
                lineTo(3.40f, 9.04f)
                lineTo(5.13f, 6.03f)
                lineTo(7.45f, 6.95f)
                arcTo(6.8f, 6.8f, 0f, false, true, 9.90f, 5.53f)
                close()
            }
            // Center hub aperture
            strokePath {
                moveTo(12f, 9.1f)
                arcTo(2.9f, 2.9f, 0f, true, false, 12f, 14.9f)
                arcTo(2.9f, 2.9f, 0f, true, false, 12f, 9.1f)
                close()
            }
        }
    }

    fun iconForOp(op: String): ImageVector {
        return when (PermCatalog.normalizeOpName(op)) {
            "GET_INSTALLED_APPS" -> AppGrid
            "READ_CLIPBOARD", "WRITE_CLIPBOARD" -> ClipboardOff
            "READ_CONTACTS", "WRITE_CONTACTS" -> Contacts
            "READ_CALL_LOG", "READ_PHONE_STATE" -> Phone
            "READ_SMS", "RECEIVE_SMS" -> Message
            "READ_CALENDAR" -> Calendar
            "GET_USAGE_STATS" -> ActivityPulse
            "MOTION_SENSORS" -> MotionSensor
            "FINE_LOCATION", "COARSE_LOCATION", "MONITOR_LOCATION" -> LocationPin
            "BLUETOOTH_SCAN" -> Bluetooth
            "BODY_SENSORS", "ACTIVITY_RECOGNITION" -> ActivityPulse
            "CAMERA" -> Camera
            "RECORD_AUDIO" -> Mic
            "READ_MEDIA_IMAGES",
            "READ_MEDIA_VIDEO",
            "READ_MEDIA_AUDIO",
            "READ_EXTERNAL_STORAGE",
            "MANAGE_EXTERNAL_STORAGE" -> FolderLock
            "POST_NOTIFICATION" -> Bell
            "SYSTEM_ALERT_WINDOW" -> Layers
            "REQUEST_INSTALL_PACKAGES" -> Import
            "RUN_ANY_IN_BACKGROUND" -> Bolt
            "PROJECT_MEDIA" -> EyeOff
            "WRITE_SETTINGS" -> Tune
            "ANDROID_ID", "SPOOF_ANDROID_ID" -> Fingerprint
            "TRACKER_BLOCK" -> ShieldAlert
            else -> ShieldCheck
        }
    }

    fun iconForCategory(cat: PermCategory): ImageVector = when (cat) {
        PermCategory.PRIVACY -> Fingerprint
        PermCategory.LOCATION_SENSOR -> LocationPin
        PermCategory.MEDIA_STORAGE -> FolderLock
        PermCategory.BEHAVIOR -> Tune
    }
}

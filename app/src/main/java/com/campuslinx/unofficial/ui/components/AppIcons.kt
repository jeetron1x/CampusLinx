package com.campuslinx.unofficial.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Hand-drawn line icons (24 x 24 viewport) so the app does not need an icon pack.
 * They are monochrome masks: [androidx.compose.material3.Icon] tints them.
 */
object AppIcons {
    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.line(
        width: Float = 1.8f,
        d: PathBuilder.() -> Unit,
    ): ImageVector.Builder = path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = d,
    )

    private fun ImageVector.Builder.dot(cx: Float, cy: Float, r: Float): ImageVector.Builder = path(
        fill = SolidColor(Color.Black),
        pathBuilder = {
            moveTo(cx, cy - r)
            arcToRelative(r, r, 0f, true, true, 0.001f, 0f)
            close()
        },
    )

    private fun ImageVector.Builder.circle(cx: Float, cy: Float, r: Float, width: Float = 1.8f): ImageVector.Builder = line(width) {
        moveTo(cx + r, cy)
        arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
        arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
        close()
    }

    val Home: ImageVector by lazy {
        icon("Home") {
            line {
                moveTo(3f, 11.2f); lineTo(12f, 3.2f); lineTo(21f, 11.2f)
                moveTo(5.6f, 9.4f); lineTo(5.6f, 20.2f); lineTo(18.4f, 20.2f); lineTo(18.4f, 9.4f)
                moveTo(9.8f, 20.2f); lineTo(9.8f, 14.6f); lineTo(14.2f, 14.6f); lineTo(14.2f, 20.2f)
            }
        }
    }

    val Attendance: ImageVector by lazy {
        icon("Attendance") {
            circle(12f, 12f, 9f)
            line {
                moveTo(7.8f, 12.2f); lineTo(10.8f, 15.2f); lineTo(16.4f, 9.2f)
            }
        }
    }

    val More: ImageVector by lazy {
        icon("More") {
            dot(7f, 7f, 2.1f); dot(17f, 7f, 2.1f); dot(7f, 17f, 2.1f); dot(17f, 17f, 2.1f)
        }
    }

    val Calendar: ImageVector by lazy {
        icon("Calendar") {
            line {
                moveTo(5f, 5.5f); lineTo(19f, 5.5f)
                quadTo(20.5f, 5.5f, 20.5f, 7f)
                lineTo(20.5f, 19f)
                quadTo(20.5f, 20.5f, 19f, 20.5f)
                lineTo(5f, 20.5f)
                quadTo(3.5f, 20.5f, 3.5f, 19f)
                lineTo(3.5f, 7f)
                quadTo(3.5f, 5.5f, 5f, 5.5f)
                close()
                moveTo(3.5f, 10f); lineTo(20.5f, 10f)
                moveTo(8f, 3.2f); lineTo(8f, 7f)
                moveTo(16f, 3.2f); lineTo(16f, 7f)
            }
            dot(8.2f, 14.2f, 1.1f); dot(12f, 14.2f, 1.1f); dot(15.8f, 14.2f, 1.1f)
        }
    }

    val Results: ImageVector by lazy {
        icon("Results") {
            line {
                moveTo(4f, 20f); lineTo(20f, 20f)
                moveTo(7f, 20f); lineTo(7f, 13.2f)
                moveTo(12f, 20f); lineTo(12f, 7.4f)
                moveTo(17f, 20f); lineTo(17f, 10.6f)
            }
        }
    }

    val Bell: ImageVector by lazy {
        icon("Bell") {
            line {
                moveTo(6f, 17f); lineTo(6f, 11f)
                curveTo(6f, 7.4f, 8.5f, 5f, 12f, 5f)
                curveTo(15.5f, 5f, 18f, 7.4f, 18f, 11f)
                lineTo(18f, 17f)
                moveTo(4f, 17f); lineTo(20f, 17f)
                moveTo(10f, 20f); curveTo(10.6f, 21.2f, 13.4f, 21.2f, 14f, 20f)
                moveTo(12f, 3f); lineTo(12f, 5f)
            }
        }
    }

    val Book: ImageVector by lazy {
        icon("Book") {
            line {
                moveTo(4f, 5.4f)
                curveTo(6.2f, 4.4f, 9.6f, 4.5f, 12f, 6f)
                curveTo(14.4f, 4.5f, 17.8f, 4.4f, 20f, 5.4f)
                lineTo(20f, 18.6f)
                curveTo(17.8f, 17.6f, 14.4f, 17.6f, 12f, 19.1f)
                curveTo(9.6f, 17.6f, 6.2f, 17.6f, 4f, 18.6f)
                close()
                moveTo(12f, 6f); lineTo(12f, 19.1f)
            }
        }
    }

    val Shield: ImageVector by lazy {
        icon("Shield") {
            line {
                moveTo(12f, 3.4f); lineTo(19f, 6f); lineTo(19f, 11.6f)
                curveTo(19f, 15.6f, 16f, 18.6f, 12f, 20.6f)
                curveTo(8f, 18.6f, 5f, 15.6f, 5f, 11.6f)
                lineTo(5f, 6f)
                close()
                moveTo(9f, 11.8f); lineTo(11.2f, 14f); lineTo(15.3f, 9.6f)
            }
        }
    }

    val Grievance: ImageVector by lazy {
        icon("Grievance") {
            line {
                moveTo(6.4f, 4.6f); lineTo(17.6f, 4.6f)
                curveTo(19.3f, 4.6f, 20.6f, 5.9f, 20.6f, 7.6f)
                lineTo(20.6f, 14f)
                curveTo(20.6f, 15.7f, 19.3f, 17f, 17.6f, 17f)
                lineTo(11f, 17f); lineTo(7f, 20.6f); lineTo(7f, 17f)
                curveTo(5.3f, 17f, 4f, 15.7f, 4f, 14f)
                lineTo(4f, 7.6f)
                curveTo(4f, 5.9f, 5.3f, 4.6f, 6.4f, 4.6f)
                close()
                moveTo(8f, 9.2f); lineTo(16f, 9.2f)
                moveTo(8f, 12.6f); lineTo(13.4f, 12.6f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            circle(12f, 12f, 9f)
            line {
                moveTo(10f, 8.4f); lineTo(15.6f, 12f); lineTo(10f, 15.6f); close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            circle(12f, 12f, 3.1f)
            line {
                moveTo(16.6f, 12f); lineTo(19.4f, 12f)
                moveTo(7.4f, 12f); lineTo(4.6f, 12f)
                moveTo(12f, 7.4f); lineTo(12f, 4.6f)
                moveTo(12f, 16.6f); lineTo(12f, 19.4f)
                moveTo(15.3f, 8.7f); lineTo(17.3f, 6.7f)
                moveTo(8.7f, 15.3f); lineTo(6.7f, 17.3f)
                moveTo(15.3f, 15.3f); lineTo(17.3f, 17.3f)
                moveTo(8.7f, 8.7f); lineTo(6.7f, 6.7f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            line { moveTo(9.4f, 5.4f); lineTo(16f, 12f); lineTo(9.4f, 18.6f) }
        }
    }

    val ArrowLeft: ImageVector by lazy {
        icon("ArrowLeft") {
            line {
                moveTo(14.6f, 5.4f); lineTo(8f, 12f); lineTo(14.6f, 18.6f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            line { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            line { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
        }
    }

    val Clock: ImageVector by lazy {
        icon("Clock") {
            circle(12f, 12f, 9f)
            line {
                moveTo(12f, 7f); lineTo(12f, 12.2f); lineTo(15.6f, 14.2f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            line { moveTo(5f, 12.6f); lineTo(10f, 17.6f); lineTo(19f, 6.6f) }
        }
    }

    val External: ImageVector by lazy {
        icon("External") {
            line {
                moveTo(9.4f, 5.6f); lineTo(5.6f, 5.6f); lineTo(5.6f, 18.4f); lineTo(18.4f, 18.4f); lineTo(18.4f, 14.6f)
                moveTo(12.4f, 11.6f); lineTo(18.8f, 5.2f)
                moveTo(14f, 5.2f); lineTo(18.8f, 5.2f); lineTo(18.8f, 10f)
            }
        }
    }

    val Person: ImageVector by lazy {
        icon("Person") {
            circle(12f, 8f, 3.8f)
            line {
                moveTo(4.8f, 20f)
                curveTo(4.8f, 16.4f, 8f, 14.2f, 12f, 14.2f)
                curveTo(16f, 14.2f, 19.2f, 16.4f, 19.2f, 20f)
            }
        }
    }

    val ArrowRight: ImageVector by lazy {
        icon("ArrowRight") {
            line {
                moveTo(4.8f, 12f); lineTo(19.2f, 12f)
                moveTo(13.6f, 6.4f); lineTo(19.2f, 12f); lineTo(13.6f, 17.6f)
            }
        }
    }

    /** Open eye: password is visible (tap to hide). */
    val Eye: ImageVector by lazy {
        icon("Eye") {
            line {
                moveTo(2.6f, 12f)
                curveTo(5.2f, 7.4f, 8.4f, 5.4f, 12f, 5.4f)
                curveTo(15.6f, 5.4f, 18.8f, 7.4f, 21.4f, 12f)
                curveTo(18.8f, 16.6f, 15.6f, 18.6f, 12f, 18.6f)
                curveTo(8.4f, 18.6f, 5.2f, 16.6f, 2.6f, 12f)
                close()
            }
            circle(12f, 12f, 2.9f)
        }
    }

    /** Crossed-out eye: password is hidden (tap to show). */
    val EyeOff: ImageVector by lazy {
        icon("EyeOff") {
            line {
                moveTo(3.4f, 3.4f); lineTo(20.6f, 20.6f)
                moveTo(9.6f, 5.8f)
                curveTo(10.4f, 5.5f, 11.2f, 5.4f, 12f, 5.4f)
                curveTo(15.6f, 5.4f, 18.8f, 7.4f, 21.4f, 12f)
                curveTo(20.5f, 13.6f, 19.4f, 14.9f, 18.2f, 15.9f)
                moveTo(15f, 16.6f)
                curveTo(14.1f, 17.1f, 13.1f, 17.5f, 12f, 17.5f)
                curveTo(8.4f, 17.5f, 5.2f, 15.5f, 2.6f, 12f)
                curveTo(3.8f, 9.8f, 5.4f, 8.1f, 7.3f, 7f)
            }
            line {
                moveTo(10.2f, 10.3f)
                curveTo(10.8f, 9.7f, 11.6f, 9.4f, 12.5f, 9.5f)
                curveTo(13.9f, 9.6f, 15f, 10.8f, 15.1f, 12.2f)
                curveTo(15.1f, 12.9f, 14.9f, 13.6f, 14.4f, 14.1f)
            }
        }
    }

    /** Circular arrow used for "get a new captcha" / refresh actions. */
    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            line {
                moveTo(19.2f, 12f)
                curveTo(19.2f, 16f, 16f, 19.2f, 12f, 19.2f)
                curveTo(8f, 19.2f, 4.8f, 16f, 4.8f, 12f)
                curveTo(4.8f, 8f, 8f, 4.8f, 12f, 4.8f)
                curveTo(14.8f, 4.8f, 17.2f, 6.2f, 18.5f, 8.4f)
                moveTo(18.9f, 4.2f); lineTo(18.9f, 8.6f); lineTo(14.5f, 8.6f)
            }
        }
    }
}

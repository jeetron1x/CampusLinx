package com.campuslinx.unofficial.adventure

import kotlin.math.hypot

data class Spirit(val name: String, val element: String, val x: Float, val y: Float, val lore: String)
val spirits = listOf(
    Spirit("Solkit", "Central Library", 92f, 327f, "Keeps watch over the library steps."),
    Spirit("Rill", "C-Block", 152f, 239f, "Knows every shortcut around C-Block."),
    Spirit("Budhorn", "E-Block Lawn", 191f, 370f, "Leaves four-leaf clovers on the lawn."),
    Spirit("Cirro", "Admin", 111f, 187f, "Collects clouds above the administrative block."),
    Spirit("Cindral", "F-Block", 253f, 235f, "Runs on the heat of a thousand processors."),
    Spirit("Asterfin", "Auditorium", 234f, 213f, "Conducts a chorus of echoes."),
    Spirit("Nectar", "Cafeteria", 284f, 316f, "Always first in the lunch queue."),
    Spirit("Lunelle", "Basketball", 109f, 351f, "Practises free throws under the moon.")
)
const val REACH = 32f
fun Spirit.distance(x: Float, y: Float) = hypot(this.x - x, this.y - y)
fun Spirit.within(x: Float, y: Float) = distance(x,y) <= REACH

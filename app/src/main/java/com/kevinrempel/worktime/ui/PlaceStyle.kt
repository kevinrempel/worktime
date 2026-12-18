package com.kevinrempel.worktime.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Pastel colours a place can have (no mint). tint = chip background, onTint = text on it,
 * solid = bars, ring and dots. Also used as plain ARGB ints by the widget and the notification.
 */
enum class PlaceColor(
    val key: String,
    private val lTint: Long, private val lOn: Long, private val lSolid: Long,
    private val dTint: Long, private val dOn: Long, private val dSolid: Long,
) {
    BLUE("blue", 0xFFDCE7FF, 0xFF1B3A80, 0xFF4C7BE0, 0xFF1E2B48, 0xFFCFDDFF, 0xFF6E95F0),
    PEACH("peach", 0xFFFFE3D0, 0xFF7A3A12, 0xFFEE8A4C, 0xFF42291A, 0xFFFFD6BC, 0xFFF59A62),
    ORCHID("orchid", 0xFFF5DDF6, 0xFF66206E, 0xFFB65CC4, 0xFF3D2140, 0xFFF8D2FC, 0xFFD07EDC),
    ROSE("rose", 0xFFFBDDE6, 0xFF6E2238, 0xFFE0607E, 0xFF42232E, 0xFFFFD0DE, 0xFFF08AA3),
    SKY("sky", 0xFFD6F0FB, 0xFF0E4A63, 0xFF3AA7D6, 0xFF15323F, 0xFFC8ECFA, 0xFF5FC0EA),
    LILAC("lilac", 0xFFE9E5FB, 0xFF3A2F72, 0xFF7B6AD8, 0xFF2B2747, 0xFFDCD5FF, 0xFF9C8FF0),
    SAND("sand", 0xFFF1E6D6, 0xFF5A4325, 0xFFB08A55, 0xFF382D20, 0xFFF0DFC6, 0xFFCCA673),
    SLATE("slate", 0xFFE3E6EE, 0xFF333A4D, 0xFF6B7390, 0xFF2A2E3A, 0xFFD3D8E6, 0xFF8F97B0);

    fun tint(dark: Boolean) = Color(if (dark) dTint else lTint)
    fun onTint(dark: Boolean) = Color(if (dark) dOn else lOn)
    fun solid(dark: Boolean) = Color(if (dark) dSolid else lSolid)
    fun tintArgb(dark: Boolean) = (if (dark) dTint else lTint).toInt()
    fun onTintArgb(dark: Boolean) = (if (dark) dOn else lOn).toInt()
    fun solidArgb(dark: Boolean) = (if (dark) dSolid else lSolid).toInt()

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: SLATE
    }
}

enum class PlaceIcon(val key: String, val vector: ImageVector) {
    OFFICE("office", Icons.Filled.Apartment),
    HOME("home", Icons.Filled.Home),
    LAB("lab", Icons.Filled.Science),
    MEETING("meeting", Icons.Filled.Groups),
    SCHOOL("school", Icons.Filled.School),
    WORK("work", Icons.Filled.Work),
    LAPTOP("laptop", Icons.Filled.Laptop),
    LIBRARY("library", Icons.Filled.LocalLibrary),
    BIOTECH("biotech", Icons.Filled.Biotech),
    TRAIN("train", Icons.Filled.Train);

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: WORK
    }
}

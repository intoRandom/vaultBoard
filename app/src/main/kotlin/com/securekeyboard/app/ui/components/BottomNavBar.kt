package com.securekeyboard.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.RecentActors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

enum class MainTab { CONTACTS, SETTINGS, ABOUT }

@Composable
fun BottomNavBar(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit
) {
    NavigationBar {
        NavigationBarItem(
            selected = selectedTab == MainTab.CONTACTS,
            onClick = { onTabSelected(MainTab.CONTACTS) },
            icon = { Icon(Icons.Filled.RecentActors, contentDescription = "Contacts") },
            label = { Text("Contacts") }
        )
        NavigationBarItem(
            selected = selectedTab == MainTab.SETTINGS,
            onClick = { onTabSelected(MainTab.SETTINGS) },
            icon = { Icon(Icons.Filled.Settings, contentDescription = "Settings") },
            label = { Text("Settings") }
        )
        NavigationBarItem(
            selected = selectedTab == MainTab.ABOUT,
            onClick = { onTabSelected(MainTab.ABOUT) },
            icon = { Icon(Icons.Filled.Info, contentDescription = "About") },
            label = { Text("About") }
        )
    }
}
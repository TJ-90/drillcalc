package com.drillcalc.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Placeholder that proves the iPhone pipeline: the blue fills the whole display, the red bands sit on the very top
// and bottom edges, and the text stays inside the safe area.
@Composable
fun App() {
    MaterialTheme {
        Box(Modifier.fillMaxSize().background(Color(0xFF1E4F8F))) {
            Box(Modifier.fillMaxWidth().height(10.dp).background(Color.Red).align(Alignment.TopCenter))
            Box(Modifier.fillMaxWidth().height(10.dp).background(Color.Red).align(Alignment.BottomCenter))
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("DrillCalc", color = Color.White, style = MaterialTheme.typography.headlineLarge)
                Text("Inside the safe area", color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

package com.justdraw.wireframe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.justdraw.wireframe.ui.EditorScreen
import com.justdraw.wireframe.ui.JustDrawTheme

class MainActivity : ComponentActivity() {

    private val vm: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JustDrawTheme {
                EditorScreen(vm)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        vm.flush()
    }
}

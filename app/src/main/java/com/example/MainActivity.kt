package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.ThemePreference
import com.example.ui.AxiomViewModel
import com.example.ui.WorkspaceDestination
import com.example.ui.calculator.CalculatorScreen
import com.example.ui.domain.DomainToolsWorkspace
import com.example.ui.fitting.FittingWorkspace
import com.example.ui.graph.GraphWorkspace
import com.example.ui.hub.WorkspaceHubScreen
import com.example.ui.math.MathToolsWorkspace
import com.example.ui.table.TableWorkspace
import com.example.ui.tech.TechScriptWorkspace
import com.example.ui.ai.AiAssistantWorkspace
import com.example.ui.theme.AxiomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: AxiomViewModel = viewModel()
            val themePref by viewModel.themePreference.collectAsState()
            val destination by viewModel.currentDestination.collectAsState()

            val darkTheme = when (themePref) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.DARK -> true
                ThemePreference.LIGHT -> false
            }

            AxiomTheme(darkTheme = darkTheme) {
                Crossfade(targetState = destination, label = "workspace_nav") { dest ->
                    when (dest) {
                        WorkspaceDestination.CALCULATOR -> CalculatorScreen(viewModel)
                        WorkspaceDestination.HUB -> WorkspaceHubScreen(viewModel)
                        WorkspaceDestination.GRAPH -> GraphWorkspace(viewModel)
                        WorkspaceDestination.TABLE -> TableWorkspace(viewModel)
                        WorkspaceDestination.FITTING -> FittingWorkspace(viewModel)
                        WorkspaceDestination.MATH_TOOLS -> MathToolsWorkspace(viewModel)
                        WorkspaceDestination.DOMAIN_TOOLS -> DomainToolsWorkspace(viewModel)
                        WorkspaceDestination.TECH_SCRIPT -> TechScriptWorkspace(viewModel)
                        WorkspaceDestination.AI_ASSISTANT -> AiAssistantWorkspace(viewModel)
                    }
                }
            }
        }
    }
}

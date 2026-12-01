package com.drastic.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.drastic.app.data.ProjectRepository
import com.drastic.app.ui.editor.EditorScreen
import com.drastic.app.ui.editor.EditorViewModel
import com.drastic.app.ui.projects.ProjectsScreen
import com.drastic.app.ui.theme.DrasticTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var navController: NavHostController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val incoming = extractIncomingImage(intent)
        setContent {
            DrasticTheme {
                navController = rememberNavController()
                val repository = (application as DrasticApplication).repository

                var pendingEdit by remember { mutableStateOf(incoming) }

                NavHost(
                    navController = navController,
                    startDestination = "projects"
                ) {
                    composable("projects") {
                        ProjectsScreen(
                            repository = repository,
                            onOpenProject = { id -> navController.navigate("editor/$id") },
                            onCreateProject = { uri -> createProjectAndOpen(navController, repository, uri) }
                        )
                    }
                    composable(
                        route = "editor/{projectId}",
                        arguments = listOf(navArgument("projectId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val projectId = backStackEntry.arguments!!.getLong("projectId")
                        val vm: EditorViewModel = viewModel(
                            factory = EditorViewModel.factory(repository, projectId)
                        )
                        EditorScreen(
                            viewModel = vm,
                            onNavigateBack = { navController.popBackStack() }
                        )
                    }
                }

                // Handle ACTION_EDIT / ACTION_SEND coming from gallery apps.
                LaunchedEffect(pendingEdit) {
                    val uri = pendingEdit ?: return@LaunchedEffect
                    pendingEdit = null
                    createProjectAndOpen(navController, repository, uri)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = extractIncomingImage(intent) ?: return
        lifecycleScope.launch {
            val repository = (application as DrasticApplication).repository
            createProjectAndOpen(navController, repository, incoming)
        }
    }

    private fun extractIncomingImage(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_EDIT -> intent.data
            Intent.ACTION_SEND ->
                if (intent.type?.startsWith("image/") == true) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else null
            else -> null
        }
    }

    private fun createProjectAndOpen(
        navController: NavController,
        repository: ProjectRepository,
        uri: Uri
    ) {
        lifecycleScope.launch {
            val name = intent?.getStringExtra(Intent.EXTRA_TITLE) ?: "Measurement"
            val id = repository.createProjectFrom(uri, name)
            navController.navigate("editor/$id") {
                popUpTo("projects") { inclusive = false }
            }
        }
    }
}

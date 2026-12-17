package com.paintedmap

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import androidx.navigation3.runtime.deeplink.withBackStack
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.room.Room
import com.paintedmap.data.datastore.SettingsDataStore
import com.paintedmap.data.datastore.settingsDataStore
import com.paintedmap.data.local.AppDatabase
import com.paintedmap.data.local.MIGRATION_1_2
import com.paintedmap.data.remote.RemoteUserDataSource
import com.paintedmap.data.remote.UserApiService
import com.paintedmap.data.remote.mock.LocalMockServer
import com.paintedmap.data.remote.network.NowTokenProvider
import com.paintedmap.data.remote.network.createHttpClient
import com.paintedmap.data.repository.UserRepo
import com.paintedmap.data.worker.AuthorUpdatesWorker
import com.paintedmap.domain.model.AppSettings
import com.paintedmap.domain.model.AppThemeMode
import com.paintedmap.domain.repository.SettingsRepository
import com.paintedmap.domain.repository.UserRepository
import com.paintedmap.ui.components.NavigationContent
import com.paintedmap.ui.screens.ErrorScreen
import com.paintedmap.ui.screens.map.MapScreenContainer
import com.paintedmap.ui.screens.profile.ProfileScreenContainer
import com.paintedmap.ui.screens.settings.SettingsScreenContainer
import com.paintedmap.ui.theme.PaintedMapTheme
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.serializer

class MainActivity : ComponentActivity() {

    private var latestIntent by mutableStateOf<Intent?>(null)

    private val profileDeepLinkMatcher = UriDeepLinkMatcher(
        uriPattern = "paintedmap://user/{userId}".toUri(),
        serializer = serializer<ScreenKey.Profile>()
    ).withBackStack { match ->
        listOf(ScreenKey.Map, match.key)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        latestIntent = intent

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
        }

        val initialStack: List<NavKey> = if (intent?.data != null) {
            val request = DeepLinkRequest(uri = intent.data)
            profileDeepLinkMatcher.match(request)?.backStack ?: listOf(ScreenKey.Map)
        } else {
            listOf(ScreenKey.Map)
        }

        setContent {
            val context = LocalContext.current.applicationContext
            val settingsRepository: SettingsRepository = remember {
                SettingsDataStore(context.settingsDataStore)
            }
            val appSettings by settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            val isDark = when (appSettings.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            Log.d("Theme", "Тема: $isDark")
            PaintedMapTheme(darkTheme = isDark) {
                val backStack = rememberNavBackStack(*initialStack.toTypedArray())

                LaunchedEffect(latestIntent) {
                    val dataUri = latestIntent?.data
                    if (dataUri != null) {
                        val newRequest = DeepLinkRequest(uri = dataUri)
                        profileDeepLinkMatcher.match(newRequest)?.backStack?.let { newStack ->
                            backStack.clear()
                            backStack.addAll(newStack)
                        }
                        latestIntent = null
                    }
                }
                PaintedMapApp(
                    backStack = backStack,
                    settingsRepository = settingsRepository
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Log.d("MainActivity", "onStart")
    }

    override fun onResume() {
        super.onResume()
        Log.d("MainActivity", "onResume")
    }

    override fun onPause() {
        Log.d("MainActivity", "onPause")
        super.onPause()
    }

    override fun onStop() {
        Log.d("MainActivity", "onStop")
        super.onStop()
    }

    override fun onDestroy() {
        Log.d("MainActivity", "onDestroy")
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        latestIntent = intent
    }
}

class InsetsPaddingDecorator : NavEntryDecorator<NavKey>(
    decorate = { entry ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            entry.Content()
        }
    }
)

@Composable
private fun PaintedMapApp(
    backStack: NavBackStack<NavKey>,
    settingsRepository: SettingsRepository
) {
    val context = LocalContext.current.applicationContext
    val database = remember {
        Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "painted_map.db"
        )
            .addMigrations(MIGRATION_1_2)
            .build()
    }

    val mockServer = remember { LocalMockServer() }

    DisposableEffect(mockServer) {
        onDispose {
            CoroutineScope(Dispatchers.IO).launch {
                mockServer.stop()
            }
        }
    }

    val serverUrl by produceState<Url?>(initialValue = null, mockServer) {
        value = mockServer.startAndGetUrl()
    }

    val baseUrl = serverUrl
    if (baseUrl == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LaunchedEffect(baseUrl) {
        AuthorUpdatesWorker.schedulePeriodic(
            context = context,
            baseUrl = baseUrl.toString()
        )
    }

    val userRepository: UserRepository = remember(baseUrl) {
        val tokenProvider = NowTokenProvider("token")
        val httpClient = createHttpClient(
            baseUrl = baseUrl,
            tokens = tokenProvider
        )
        val apiService = UserApiService(httpClient)
        val remoteDataSource = RemoteUserDataSource(apiService)
        UserRepo(
            database = database,
            dao = database.userDao(),
            remote = remoteDataSource,
            settings = settingsRepository
        )
    }

    val currentKey = backStack.lastOrNull() ?: ScreenKey.Map
    val insetsDecorator = remember { InsetsPaddingDecorator() }
    val savedProfileIds = rememberSaveable { mutableStateListOf<Int>(1) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationContent(
                currentKey = currentKey as ScreenKey,
                onMapClick = {
                    if (currentKey != ScreenKey.Map) {
                        backStack.add(ScreenKey.Map)
                    }
                },
                onProfileClick = {
                    if (currentKey !is ScreenKey.Profile) {
                        savedProfileIds.forEach { id ->
                            backStack.add(ScreenKey.Profile(userId = id))
                        }
                    } else if (currentKey != ScreenKey.Profile(userId = 1)) {
                        savedProfileIds.clear()
                        savedProfileIds.add(1)
                        backStack.add(ScreenKey.Profile(userId = 1))
                    }
                },
                onSettingsClick = {
                    if (currentKey != ScreenKey.Settings) {
                        backStack.add(ScreenKey.Settings)
                    }
                }
            )
        }
    ) { innerPadding ->
        NavDisplay(
            backStack = backStack,
            onBack = {
                if (backStack.lastOrNull() is ScreenKey.Profile) {
                    if (backStack.size > 1 && backStack[backStack.size - 2] is ScreenKey.Profile) {
                        backStack.removeLastOrNull()
                        savedProfileIds.removeLastOrNull()
                    } else {
                        backStack.clear()
                        backStack.clear()
                        backStack.add(ScreenKey.Map)
                    }
                } else if (backStack.lastOrNull() is ScreenKey.Map) {
                    if (backStack.size > 1) {
                        backStack.removeLastOrNull()
                    }
                } else if (backStack.lastOrNull() is ScreenKey.Settings) {
                    backStack.clear()
                    backStack.add(ScreenKey.Map)
                } else {
                    backStack.removeLastOrNull()
                }
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
                insetsDecorator
            ),
            entryProvider = { key ->
                when (key) {
                    is ScreenKey.Map -> NavEntry(key) {
                        MapScreenContainer(
                            innerPadding = innerPadding,
                            userRepository = userRepository,
                            settingsRepository = settingsRepository
                        )
                    }

                    is ScreenKey.Profile -> NavEntry(key) {
                        ProfileScreenContainer(
                            userId = key.userId,
                            innerPadding = innerPadding,
                            userRepository = userRepository,
                            settingsRepository = settingsRepository,
                            onAuthorNavigate = { selectedAuthorId ->
                                backStack.add(ScreenKey.Profile(userId = selectedAuthorId))
                                savedProfileIds.add(selectedAuthorId)
                            }
                        )
                    }

                    is ScreenKey.Settings -> NavEntry(key) {
                        SettingsScreenContainer(
                            innerPadding = innerPadding,
                            settingsRepository = settingsRepository,
                            userRepository = userRepository,
                            onLogout = {
                                savedProfileIds.clear()
                                savedProfileIds.add(1)
                                backStack.clear()
                                backStack.add(ScreenKey.Map)
                            }
                        )
                    }

                    is ScreenKey.Error -> NavEntry(key) {
                        ErrorScreen(
                            onErrorClick = {
                                backStack.clear()
                                backStack.add(ScreenKey.Map)
                            }
                        )
                    }

                    else -> NavEntry(key) {}
                }
            }
        )
    }
}
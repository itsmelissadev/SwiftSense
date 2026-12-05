package io.github.itsmelissadev.swiftsense

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.itsmelissadev.swiftsense.data.PreferenceManager
import io.github.itsmelissadev.swiftsense.feature.alwaysondisplay.AlwaysOnDisplayScreen
import io.github.itsmelissadev.swiftsense.feature.amoledscreenprotect.AmoledScreenProtectScreen
import android.content.Intent
import android.net.Uri
import io.github.itsmelissadev.swiftsense.feature.apkinstaller.ApkInstallerScreen
import io.github.itsmelissadev.swiftsense.feature.appmanager.AppManagerScreen
import io.github.itsmelissadev.swiftsense.feature.appstopper.AppStopperScreen
import io.github.itsmelissadev.swiftsense.feature.boostsensors.BoostSensorsScreen
import io.github.itsmelissadev.swiftsense.feature.cachecleaner.CacheCleanerScreen
import io.github.itsmelissadev.swiftsense.feature.commandexecutor.CommandExecutorScreen
import io.github.itsmelissadev.swiftsense.feature.screenresolution.ScreenResolutionScreen
import io.github.itsmelissadev.swiftsense.feature.systemtables.SystemTableMacroScreen
import io.github.itsmelissadev.swiftsense.service.adb.AdbManager
import io.github.itsmelissadev.swiftsense.ui.screens.OnboardingScreen
import io.github.itsmelissadev.swiftsense.ui.screens.PermissionScreen
import io.github.itsmelissadev.swiftsense.ui.screens.SettingsScreen
import io.github.itsmelissadev.swiftsense.ui.screens.MainScreen
import io.github.itsmelissadev.swiftsense.ui.theme.SwiftSenseTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var preferenceManager: PreferenceManager
    private val pendingRoute = mutableStateOf<String?>(null)

    companion object {
        const val EXTRA_TARGET_ROUTE = "extra_target_route"

        fun createRouteIntent(context: Context, route: String): Intent {
            return Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_TARGET_ROUTE, route)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_TARGET_ROUTE)?.let { route ->
            pendingRoute.value = route
        }
        if (intent.action == Intent.ACTION_VIEW || intent.action == "android.intent.action.INSTALL_PACKAGE") {
            val targetUri = intent.data ?: intent.clipData?.getItemAt(0)?.uri
            if (targetUri != null) {
                val dialogIntent = Intent(this, io.github.itsmelissadev.swiftsense.feature.apkinstaller.PackageInstallerDialogActivity::class.java).apply {
                    data = targetUri
                    action = intent.action
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
                startActivity(dialogIntent)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        if (intent?.action == Intent.ACTION_VIEW || intent?.action == "android.intent.action.INSTALL_PACKAGE") {
            val targetUri = intent?.data ?: intent?.clipData?.getItemAt(0)?.uri
            if (targetUri != null) {
                val dialogIntent = Intent(this, io.github.itsmelissadev.swiftsense.feature.apkinstaller.PackageInstallerDialogActivity::class.java).apply {
                    data = targetUri
                    action = intent.action
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
                startActivity(dialogIntent)
                finish()
                return
            }
        }

        preferenceManager = PreferenceManager(this)
        pendingRoute.value = intent?.getStringExtra(EXTRA_TARGET_ROUTE)
        io.github.itsmelissadev.swiftsense.service.shell.ShellBridge.init(this)
        AdbManager.init(this)
        enableEdgeToEdge()

        setContent {
            val isOnboardingCompleted by preferenceManager.isOnboardingCompleted.collectAsState(
                initial = null
            )
            val themeMode by preferenceManager.themeMode.collectAsState(initial = "system")
            val dynamicColor by preferenceManager.dynamicColor.collectAsState(initial = false)
            val themeAccentColor by preferenceManager.themeAccentColor.collectAsState(initial = "pistachio")
            val language by preferenceManager.language.collectAsState(initial = "system")
            val shellMode by preferenceManager.shellMode.collectAsState(
                initial = preferenceManager.getShellModeSync()
            )

            LaunchedEffect(shellMode) {
                io.github.itsmelissadev.swiftsense.service.shell.ShellBridge.refreshNow()
            }

            LaunchedEffect(language) {
                val config = Configuration(resources.configuration)
                val locale = if (language == "system") {
                    config.locales[0] ?: Locale.getDefault()
                } else {
                    Locale.forLanguageTag(language)
                }
                Locale.setDefault(locale)
                config.setLocale(locale)
                @Suppress("DEPRECATION")
                resources.updateConfiguration(config, resources.displayMetrics)
            }

            val scope = rememberCoroutineScope()
            val navController = rememberNavController()
            val context = LocalContext.current

            val configuration = LocalConfiguration.current
            val localizedConfiguration = remember(language, configuration) {
                val config = Configuration(configuration)
                val locale = if (language == "system") {
                    configuration.locales[0] ?: Locale.getDefault()
                } else {
                    Locale.forLanguageTag(language)
                }
                config.setLocale(locale)
                config
            }
            val localizedContext = remember(localizedConfiguration) {
                context.createConfigurationContext(localizedConfiguration)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfiguration,
                LocalActivityResultRegistryOwner provides this
            ) {
                SwiftSenseTheme(
                    themeMode = themeMode,
                    dynamicColor = dynamicColor,
                    themeAccentColor = themeAccentColor
                ) {
                    if (isOnboardingCompleted != null) {
                        val startDestination = remember(isOnboardingCompleted) {
                            when {
                                isOnboardingCompleted == false -> "onboarding"
                                !checkAllPermissions(context) -> "permissions"
                                else -> "main"
                            }
                        }

                        val targetRoute by pendingRoute
                        LaunchedEffect(targetRoute, startDestination) {
                            val route = targetRoute
                            if (!route.isNullOrEmpty() && startDestination == "main") {
                                pendingRoute.value = null
                                navController.navigate(route) {
                                    launchSingleTop = true
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = startDestination
                        ) {
                            composable("onboarding") {
                                OnboardingScreen(onFinished = {
                                    scope.launch {
                                        preferenceManager.setOnboardingCompleted(true)
                                        if (!checkAllPermissions(context)) {
                                            navController.navigate("permissions") {
                                                popUpTo("onboarding") { inclusive = true }
                                            }
                                        } else {
                                            navController.navigate("main") {
                                                popUpTo("onboarding") { inclusive = true }
                                            }
                                        }
                                    }
                                })
                            }
                            composable("permissions") {
                                PermissionScreen(onAllPermissionsGranted = {
                                    navController.navigate("main") {
                                        popUpTo("permissions") { inclusive = true }
                                    }
                                })
                            }
                            composable("main") {
                                MainScreen(
                                    onNavigateToBoostSensors = { navController.navigate("boost_sensors") },
                                    onNavigateToAppManager = { navController.navigate("app_manager") },
                                    onNavigateToScreenResolution = { navController.navigate("screen_resolution") },
                                    onNavigateToAppStopper = { navController.navigate("app_stopper") },
                                    onNavigateToCacheCleaner = { navController.navigate("cache_cleaner") },
                                    onNavigateToSystemTables = { navController.navigate("system_tables") },
                                    onNavigateToCommandExecutor = { navController.navigate("command_executor") },
                                    onNavigateToAmoledScreenProtect = { navController.navigate("amoled_screen_protect") },
                                    onNavigateToAlwaysOnDisplay = { navController.navigate("always_on_display") },
                                    onNavigateToScreenRecorder = { navController.navigate("screen_recorder") },
                                    onNavigateToApkInstaller = { navController.navigate("apk_installer") },
                                    onNavigateToTurboDownloader = { navController.navigate("turbo_downloader") },
                                    onNavigateToSettings = { navController.navigate("settings") }
                                )
                            }
                            composable("boost_sensors") {
                                BoostSensorsScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("app_manager") {
                                AppManagerScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onNavigateToApkInstaller = { navController.navigate("apk_installer") }
                                )
                            }
                            composable("screen_resolution") {
                                ScreenResolutionScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("app_stopper") {
                                AppStopperScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("cache_cleaner") {
                                CacheCleanerScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("system_tables") {
                                SystemTableMacroScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("command_executor") {
                                CommandExecutorScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("always_on_display") {
                                AlwaysOnDisplayScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("amoled_screen_protect") {
                                AmoledScreenProtectScreen(onNavigateBack = { navController.popBackStack() })
                            }
                            composable("screen_recorder") {
                                io.github.itsmelissadev.swiftsense.feature.screenrecorder.ScreenRecorderScreen(
                                    onNavigateBack = { navController.popBackStack() })
                            }
                            composable("apk_installer") {
                                ApkInstallerScreen(
                                    initialUri = null,
                                    onNavigateBack = { navController.popBackStack() }
                                )
                            }
                            composable("turbo_downloader") {
                                io.github.itsmelissadev.swiftsense.feature.downloader.TurboDownloaderScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onNavigateToApkInstaller = { uri ->
                                        val dialogIntent = Intent(context, io.github.itsmelissadev.swiftsense.feature.apkinstaller.PackageInstallerDialogActivity::class.java).apply {
                                            data = uri
                                            action = Intent.ACTION_VIEW
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        }
                                        context.startActivity(dialogIntent)
                                    }
                                )
                            }
                            composable("settings") {
                                SettingsScreen(
                                    preferenceManager = preferenceManager,
                                    onNavigateBack = { navController.popBackStack() },
                                    onNavigateToUpdates = {
                                        if (!BuildConfig.IS_PLAY_STORE) {
                                            navController.navigate("updates")
                                        }
                                    }
                                )
                            }
                            if (!BuildConfig.IS_PLAY_STORE) {
                                composable("updates") {
                                    io.github.itsmelissadev.swiftsense.feature.updates.AppUpdatesScreen(
                                        onNavigateBack = { navController.popBackStack() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkAllPermissions(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }
}

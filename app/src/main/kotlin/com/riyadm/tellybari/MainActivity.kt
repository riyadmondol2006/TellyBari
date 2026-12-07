package com.riyadm.tellybari

import android.app.LocaleManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.ui.update.UpdatePrompt
import com.riyadm.tellybari.core.model.AppLanguage
import com.riyadm.tellybari.core.ui.appGraph
import com.riyadm.tellybari.core.ui.watch.StartupState
import com.riyadm.tellybari.core.ui.watch.WatchViewModel
import com.riyadm.tellybari.feature.mobile.MobileApp
import com.riyadm.tellybari.feature.tv.TvApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val watchViewModel: WatchViewModel by lazy {
        // Same key/factory as watchViewModel() in Compose, so this is the Activity-scoped shared instance.
        ViewModelProvider(this, WatchViewModel.factory(appGraph))[WatchViewModel::class.java]
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LegacyLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // TellyBari is always dark: light system-bar icons, dark scrim for 3-button navigation.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val isTv = isTelevision()
        val vm = watchViewModel
        // Keep the system splash only while the local cache is being read (a fraction of a second).
        splash.setKeepOnScreenCondition { vm.state.value.startup is StartupState.Starting }

        appGraph.playback.setSessionActivity(
            PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        observeAppLanguage()
        // Only a fresh launch carries a new deep link; after re-creation the intent was already handled.
        if (savedInstanceState == null) handleIntent(intent)

        scheduleUpdateCheck()

        setContent {
            val settings by appGraph.settings.settings.collectAsStateWithLifecycle()
            val watch by vm.state.collectAsStateWithLifecycle()
            TellyBariTheme(settings = settings, isTv = isTv) {
                Box(Modifier.fillMaxSize()) {
                    if (isTv) TvApp() else MobileApp()
                    // Never interrupts start-up: only once TV is playing (or the app is otherwise ready).
                    UpdatePrompt(appGraph.updates, allowed = watch.startup is StartupState.Ready && watch.pinRequestFor == null)
                }
            }
        }
    }

    /** One automatic update check per day, a little after start so it never competes with the first channel. */
    private fun scheduleUpdateCheck() {
        if (!appGraph.updates.isSupported) return
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                delay(UPDATE_CHECK_DELAY_MS)
                appGraph.updates.check(manual = false)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Reminder notifications open the app with the programme's channel. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != ACTION_PLAY_CHANNEL) return
        val key = intent.getStringExtra(EXTRA_CHANNEL_KEY)?.takeIf { it.isNotBlank() && it.length < 512 } ?: return
        watchViewModel.tuneByKey(key)
        // Consume it, so a later re-creation of this activity does not jump back to that channel.
        setIntent(Intent(intent).apply { action = Intent.ACTION_MAIN; removeExtra(EXTRA_CHANNEL_KEY) })
    }

    /**
     * Applies settings.appLanguage. On Android 13+ the system "App languages" screen is the source of truth at start
     * (its choice is copied into the setting); the setting is pushed to the system only when changed in the app.
     * Below Android 13 a configuration override is used.
     */
    private fun observeAppLanguage() {
        lifecycleScope.launch {
            val stored = appGraph.settings.awaitLoaded().appLanguage
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val system = getSystemService(LocaleManager::class.java)?.applicationLocales
                val fromSystem = when (system?.takeIf { !it.isEmpty }?.get(0)?.language) {
                    null -> AppLanguage.SYSTEM
                    "bn" -> AppLanguage.BENGALI
                    "en" -> AppLanguage.ENGLISH
                    else -> stored
                }
                if (fromSystem != stored) appGraph.settings.update { it.copy(appLanguage = fromSystem) }
            } else {
                applyLanguage(stored, recreateIfChanged = true)
            }
            appGraph.settings.settings.map { it.appLanguage }.distinctUntilChanged().drop(1)
                .collect { applyLanguage(it, recreateIfChanged = true) }
        }
    }

    private fun applyLanguage(language: AppLanguage, recreateIfChanged: Boolean) {
        val tag = language.tag
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = getSystemService(LocaleManager::class.java) ?: return
            val wanted = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
            if (lm.applicationLocales != wanted) lm.applicationLocales = wanted // system recreates the activity
        } else {
            val changed = LegacyLocale.store(this, tag)
            if (changed && recreateIfChanged) recreate()
        }
    }

    private fun isTelevision(): Boolean {
        val uiMode = getSystemService(UiModeManager::class.java)?.currentModeType
        return uiMode == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature("android.software.leanback")
    }

    companion object {
        /** Must match the data layer's reminder notification intent. */
        const val ACTION_PLAY_CHANNEL = "com.riyadm.tellybari.action.PLAY_CHANNEL"
        const val EXTRA_CHANNEL_KEY = "channel_key"
        private const val UPDATE_CHECK_DELAY_MS = 25_000L
    }
}

/** Per-app language for Android 8–12, persisted in a tiny private preference read synchronously at attach time. */
private object LegacyLocale {
    private const val PREFS = "tellybari_locale"
    private const val KEY = "tag"

    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    /** Returns true when the stored value changed. */
    fun store(context: Context, tag: String?): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY, null) == tag) return false
        prefs.edit { if (tag == null) remove(KEY) else putString(KEY, tag) }
        return true
    }
}

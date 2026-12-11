package io.github.landwarderer.futon.main.ui

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.view.ViewGroup
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import io.github.landwarderer.futon.SampleData
import io.github.landwarderer.futon.core.db.MangaDatabase
import io.github.landwarderer.futon.core.network.MangaHttpClient
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.ContinueScreens
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.history.data.HistoryRepository
import io.github.landwarderer.futon.image.ui.CoverImageView
import io.github.landwarderer.futon.reader.initializeReaderTestWorkManager
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * 11.0 preview: with "Continue with cover" on, the dock's Continue button never showed the cover. The main screen is
 * started with a manga in the history, and the dock must hold a visible cover under its Continue button.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MainScreenDockCoverTest {

	@get:Rule val hilt = HiltAndroidRule(this)

	@Inject lateinit var settings: AppSettings

	@Inject lateinit var history: HistoryRepository

	@Inject lateinit var database: MangaDatabase

	// Built here, off the main thread, as in RapidTabSelectionTest.
	@Inject @MangaHttpClient lateinit var httpClient: OkHttpClient

	private val context = InstrumentationRegistry.getInstrumentation().targetContext
	private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
	private val keys = listOf(
		AppSettings.KEY_DOCK_STYLE,
		AppSettings.KEY_MAIN_FAB_ROUND,
		AppSettings.KEY_CONTINUE_SCREENS,
		AppSettings.KEY_MAIN_FAB,
		AppSettings.KEY_DOCK_FULL_WIDTH,
	)
	private var saved: Map<String, Any?> = emptyMap()

	@Before
	fun setUp() {
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		initializeReaderTestWorkManager(context)
		hilt.inject()
		saved = keys.associateWith { prefs.all[it] }
		settings.onboardingVersion = AppSettings.CURRENT_ONBOARDING_VERSION
		settings.sourcesVersion = 1
		settings.isModeSwitcherSpotlightShown = true
		if (Build.VERSION.SDK_INT >= 33) {
			instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
		}
		runBlocking {
			database.clearAllTables()
			// The history stores a manga with its chapters. Its cover is a local file: the sample's own cover lives on a
			// host that no longer answers, and the test is about the dock, not the network.
			val file = java.io.File(context.filesDir, "dock-cover-test.png")
			android.graphics.Bitmap.createBitmap(130, 180, android.graphics.Bitmap.Config.ARGB_8888).run {
				eraseColor(android.graphics.Color.rgb(200, 60, 60))
				file.outputStream().use { compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
			}
			val manga = SampleData.mangaDetails.copy(coverUrl = "file://${file.absolutePath}")
			history.addOrUpdate(manga, checkNotNull(manga.chapters).first().id, 0, 0, 0.4f, force = true)
		}
	}

	@After
	fun tearDown() {
		prefs.edit {
			for ((key, value) in saved) {
				when (value) {
					null -> remove(key)
					is Boolean -> putBoolean(key, value)
					is String -> putString(key, value)
				}
			}
		}
		database.clearAllTables()
	}

	@Test
	fun theContinueButtonShowsTheCoverOnTheFloatingDock() = assertCover(fullWidth = false)

	@Test
	fun theContinueButtonShowsTheCoverOverTheFullWidth() = assertCover(fullWidth = true)

	private fun assertCover(fullWidth: Boolean) {
		prefs.edit {
			putString(AppSettings.KEY_DOCK_STYLE, DockStyle.FLOATING.name)
			putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, true)
			putString(AppSettings.KEY_CONTINUE_SCREENS, ContinueScreens.ALL.name)
			putBoolean(AppSettings.KEY_MAIN_FAB, true)
			putBoolean(AppSettings.KEY_DOCK_FULL_WIDTH, fullWidth)
		}
		// What Continue opens comes from the history; without it there is no cover to show.
		val last = runBlocking { history.observeLast().first() }
		assertNotNull("No manga in the history", last)
		assertTrue("The history's manga has no cover", !last?.coverUrl.isNullOrBlank())
		ActivityScenario.launch(MainActivity::class.java).use { scenario ->
			val deadline = SystemClock.elapsedRealtime() + 15_000
			var state = ""
			var isShown = false
			while (!isShown && SystemClock.elapsedRealtime() < deadline) {
				scenario.onActivity { activity ->
					val dock = checkNotNull(activity.bottomNav)
					val cover = (0 until dock.childCount).map { dock.getChildAt(it) }.filterIsInstance<CoverImageView>()
						.firstOrNull()
					val button = dock.continueButton
					val shown = dock.javaClass.getDeclaredField("continueManga").apply { isAccessible = true }.get(dock)
					state = "dock manga=${(shown as? org.koitharu.kotatsu.parsers.model.Manga)?.coverUrl}, " +
						"appearance=${dock.appearance}, button visible=${button.isVisible} alpha=${button.alpha} ${button.width}x${button.height}, " +
						"cover=${cover?.let { "visible=${it.isVisible} alpha=${it.alpha} ${it.width}x${it.height} " +
							"at ${it.left},${it.top} drawable=${it.drawable} result=${coil3.util.CoilUtils.result(it)}" }}"
					isShown = button.isVisible && button.alpha == 1f && cover != null && cover.isVisible &&
						cover.width > 0 && cover.left == button.left && cover.top == button.top &&
						coil3.util.CoilUtils.result(cover) is coil3.request.SuccessResult &&
						(cover.parent as ViewGroup) === dock
				}
				if (!isShown) SystemClock.sleep(100)
			}
			assertTrue("The dock shows no cover under Continue: $state", isShown)
		}
	}
}

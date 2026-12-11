package io.github.landwarderer.futon.e2e

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.landwarderer.futon.core.exceptions.CloudFlareBlockedException
import io.github.landwarderer.futon.core.exceptions.CloudFlareProtectedException
import io.github.landwarderer.futon.core.exceptions.InteractiveActionRequiredException
import io.github.landwarderer.futon.core.parser.MangaRepository
import io.github.landwarderer.futon.mihon.MihonExtensionManager
import io.github.landwarderer.futon.mihon.extensions.install.ExtensionInstallService
import io.github.landwarderer.futon.mihon.extensions.repo.ExtensionRepoService
import io.github.landwarderer.futon.mihon.extensions.repo.ExternalExtensionType
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.internal.platform.PlatformRegistry
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject

/**
 * End-to-end run of Mihon extensions from a real repository on a device: Clio reads the repository index (index.pb),
 * downloads the chosen extensions with its own install service, the extensions are installed as packages, Clio loads
 * them and every source loads its popular list and the details of its first title.
 *
 * Network outcomes (Cloudflare, sites that are down) are reported, not asserted: every result is logged with the tag
 * [TAG] as `result|<package>|<source>|<stage>|<outcome>|<ms>|<detail>`. The test fails only when the index cannot be
 * read or no chosen extension loads.
 *
 * Arguments: `e2eIndex` (index URL), `e2ePackages` (comma-separated package names).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class KeiyoushiExtensionsE2ETest {

	@get:Rule
	val hiltRule = HiltAndroidRule(this)

	@Inject
	lateinit var repoService: ExtensionRepoService

	@Inject
	lateinit var installService: ExtensionInstallService

	@Inject
	lateinit var extensionManager: MihonExtensionManager

	@Inject
	lateinit var repositoryFactory: MangaRepository.Factory

	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Before
	fun setUp() {
		// BaseApp.onCreate sets this in the app (the androidx.startup provider is removed); the Hilt test application
		// does not run it, and OkHttp's public suffix list needs it.
		PlatformRegistry.applicationContext = instrumentation.targetContext.applicationContext
		hiltRule.inject()
	}

	@Test
	fun extensionsFromTheRepositoryLoadTheirSources() = runBlocking {
		val args = InstrumentationRegistry.getArguments()
		val indexUrl = args.getString("e2eIndex") ?: DEFAULT_INDEX
		val packages = args.getString("e2ePackages").orEmpty().split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
		assertTrue("No packages given (argument e2ePackages)", packages.isNotEmpty())

		// 1. The repository index, read by Clio.
		val startedAt = System.currentTimeMillis()
		val repo = repoService.fetchRepoDetails(indexUrl, ExternalExtensionType.MIHON)
		val available = repoService.fetchAvailableExtensionsOrThrow(repo)
		report("index", repo.displayName, "index", "OK", startedAt, "extensions=${available.size} signingKey=${repo.signingKeyFingerprint}")
		assertTrue("The index lists no extensions", available.isNotEmpty())

		// 2. Download with Clio's install service and install as packages.
		val installed = mutableListOf<String>()
		for (pkg in packages) {
			val extension = available.firstOrNull { it.pkgName == pkg }
			if (extension == null) {
				report(pkg, "-", "install", "NOT_IN_INDEX", System.currentTimeMillis(), "")
				continue
			}
			val t0 = System.currentTimeMillis()
			try {
				withTimeout(DOWNLOAD_TIMEOUT_MS) { installService.createInstallIntent(extension) }
				val apk = File(instrumentation.targetContext.cacheDir, "extension-installs/${extension.pkgName}-${extension.versionCode}.apk")
				check(apk.isFile && apk.length() > 0) { "APK not downloaded: $apk" }
				val output = installApk(apk)
				if (output.contains("Success")) {
					installed += pkg
					report(pkg, "-", "install", "OK", t0, "v${extension.versionName} lib=${extension.libVersion} ${apk.length()} bytes")
				} else {
					report(pkg, "-", "install", "FAILED", t0, output.trim())
				}
				apk.delete()
			} catch (e: Throwable) {
				report(pkg, "-", "install", "FAILED", t0, e.describe())
			}
		}

		// 3. Clio loads the installed extensions.
		val loadStart = System.currentTimeMillis()
		extensionManager.loadExtensions()
		val sources = extensionManager.getMihonMangaSources().filter { it.pkgName in installed }
		for (failed in extensionManager.failedExtensions.value.filter { it.pkgName in installed }) {
			report(failed.pkgName, "-", "load", "FAILED", loadStart, failed.message)
		}
		report("load", "-", "load", "OK", loadStart, "installed=${installed.size} sources=${sources.size}")
		assertTrue("No chosen extension was loaded (installed: $installed)", sources.isNotEmpty())

		// 4. One source per extension: English if it has one, else the first.
		val chosen = sources.groupBy { it.pkgName }.map { (_, group) ->
			group.firstOrNull { it.catalogueSource.lang == "en" } ?: group.first()
		}
		for (source in chosen) {
			val name = "${source.catalogueSource.name} (${source.catalogueSource.lang})"
			val repository = repositoryFactory.create(source)
			val t0 = System.currentTimeMillis()
			val list = try {
				withTimeout(REQUEST_TIMEOUT_MS) { repository.getList(0, null, null) }
			} catch (e: Throwable) {
				report(source.pkgName, name, "popular", e.outcome(), t0, e.describe())
				continue
			}
			report(source.pkgName, name, "popular", if (list.isEmpty()) "EMPTY" else "OK", t0, "titles=${list.size}")
			val first = list.firstOrNull() ?: continue
			val t1 = System.currentTimeMillis()
			try {
				val details = withTimeout(REQUEST_TIMEOUT_MS) { repository.getDetails(first) }
				report(source.pkgName, name, "details", "OK", t1, "chapters=${details.chapters?.size ?: 0}")
			} catch (e: Throwable) {
				report(source.pkgName, name, "details", e.outcome(), t1, e.describe())
			}
		}
	}

	/** Streams the APK into `pm install` through the shell, so no file needs to be readable by the shell user. */
	private fun installApk(apk: File): String {
		val streams = instrumentation.uiAutomation.executeShellCommandRw(
			"pm install -r --bypass-low-target-sdk-block -S ${apk.length()}",
		)
		val stdout = streams[0]
		val stdin = streams[1]
		ParcelFileDescriptor.AutoCloseOutputStream(stdin).use { out ->
			FileInputStream(apk).use { it.copyTo(out) }
		}
		return ParcelFileDescriptor.AutoCloseInputStream(stdout).use { it.readBytes().decodeToString() }
	}

	private fun Throwable.outcome(): String {
		val chain = generateSequence(this) { it.cause }.take(10).toList()
		return when {
			chain.any { it is CloudFlareProtectedException } -> "CF_SOLVE_NEEDED"
			chain.any { it is CloudFlareBlockedException } -> "CF_BLOCKED"
			chain.any { it is InteractiveActionRequiredException } -> "INTERACTIVE_ACTION"
			chain.any { it is kotlinx.coroutines.TimeoutCancellationException } -> "TIMEOUT"
			else -> "ERROR"
		}
	}

	private fun Throwable.describe(): String =
		generateSequence(this) { it.cause }.take(4).joinToString(" <- ") {
			"${it.javaClass.simpleName}: ${it.message?.take(160)?.replace('\n', ' ')?.replace('|', '/')}"
		}

	private fun report(pkg: String, source: String, stage: String, outcome: String, startedAt: Long, detail: String) {
		val ms = System.currentTimeMillis() - startedAt
		Log.i(TAG, "result|$pkg|$source|$stage|$outcome|$ms|${detail.replace('\n', ' ')}")
	}

	private companion object {
		const val TAG = "ClioE2E"
		const val DEFAULT_INDEX = "https://github.com/keiyoushi/extensions/raw/repo/index.pb"
		const val DOWNLOAD_TIMEOUT_MS = 120_000L
		const val REQUEST_TIMEOUT_MS = 120_000L
	}
}

package io.github.landwarderer.futon.core.prefs

import android.content.Context
import io.github.landwarderer.futon.mihon.parsers.network.UserAgents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.mockito.Mockito.mock

class UserAgentPresetTest {

	private val prefs = InMemoryPreferences()
	private val settings = AppSettings(mock(Context::class.java), prefs)

	@Test
	fun aNewInstallKeepsTheWebViewAgent() {
		assertNull(settings.userAgentOverride)
	}

	@Test
	fun aPresetSetsItsAgent() {
		prefs.edit().putString(AppSettings.KEY_USER_AGENT_PRESET, UserAgentPreset.FIREFOX_MOBILE.name).commit()
		assertEquals(UserAgents.FIREFOX_MOBILE, settings.userAgentOverride)
	}

	@Test
	fun aCustomAgentIsTrimmed() {
		prefs.edit()
			.putString(AppSettings.KEY_USER_AGENT_PRESET, UserAgentPreset.CUSTOM.name)
			.putString(AppSettings.KEY_USER_AGENT_CUSTOM, "  Mozilla/5.0 (Test)  ")
			.commit()
		assertEquals("Mozilla/5.0 (Test)", settings.userAgentOverride)
	}

	/** OkHttp rejects header values outside printable ASCII; such a value must not reach a request. */
	@Test
	fun anEmptyOrInvalidCustomAgentFallsBackToTheWebView() {
		for (value in listOf(null, "", "   ", "Mozilla/5.0 (Tést)", "line\nbreak")) {
			prefs.edit()
				.putString(AppSettings.KEY_USER_AGENT_PRESET, UserAgentPreset.CUSTOM.name)
				.putString(AppSettings.KEY_USER_AGENT_CUSTOM, value)
				.commit()
			assertNull(value, settings.userAgentOverride)
		}
	}

	@Test
	fun theCustomTextIsIgnoredForAPreset() {
		prefs.edit()
			.putString(AppSettings.KEY_USER_AGENT_PRESET, UserAgentPreset.WEBVIEW.name)
			.putString(AppSettings.KEY_USER_AGENT_CUSTOM, "Mozilla/5.0 (Test)")
			.commit()
		assertNull(settings.userAgentOverride)
	}
}

package io.github.landwarderer.futon.core.prefs

import androidx.annotation.Keep
import androidx.annotation.StringRes
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.mihon.parsers.network.UserAgents

/**
 * The User-Agent that sources present by default. [WEBVIEW] is the device's own WebView agent without its WebView
 * markers: Cloudflare binds a verification to the agent and compares it with the browser that solved it, which is
 * that WebView. The fixed agents are Kototoro's presets (settings/sources/UserAgentPresets.kt).
 */
@Keep
enum class UserAgentPreset(
	@StringRes val titleResId: Int,
	val value: String?,
) {
	WEBVIEW(R.string.user_agent_webview, null),
	CHROME_MOBILE(R.string.user_agent_chrome_mobile, UserAgents.CHROME_MOBILE),
	FIREFOX_MOBILE(R.string.user_agent_firefox_mobile, UserAgents.FIREFOX_MOBILE),
	CHROME_DESKTOP(R.string.user_agent_chrome_desktop, UserAgents.CHROME_DESKTOP),
	FIREFOX_DESKTOP(R.string.user_agent_firefox_desktop, UserAgents.FIREFOX_DESKTOP),
	CUSTOM(R.string.user_agent_custom, null),
}

package io.github.landwarderer.futon.core.network.webview

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The sites shown in a browser screen of the app (the in-app browser and the Cloudflare check). While a site is open
 * there, the off-screen solver leaves it alone: two WebViews running the same challenge share one cookie store, slow
 * each other down and can keep Cloudflare from passing either of them.
 */
@Singleton
class OpenWebViewHosts @Inject constructor() {

	private val counts = ConcurrentHashMap<String, Int>()

	fun open(host: String) {
		val key = host.normalize() ?: return
		counts.merge(key, 1, Int::plus)
	}

	fun close(host: String) {
		val key = host.normalize() ?: return
		counts.computeIfPresent(key) { _, count -> (count - 1).takeIf { it > 0 } }
	}

	/** True when [host], a parent domain of it or one of its subdomains is open in a browser screen. */
	fun isOpen(host: String): Boolean {
		val key = host.normalize() ?: return false
		return counts.keys.any { it == key || it.endsWith(".$key") || key.endsWith(".$it") }
	}

	private fun String.normalize(): String? = trim().trimEnd('.').lowercase().takeIf { it.isNotEmpty() }
}

package io.github.landwarderer.futon.settings.sources.manager

import androidx.annotation.StringRes
import io.github.landwarderer.futon.R

/** The tabs of the sources screen, in their order. */
enum class SourcesManagerTab(@StringRes val titleResId: Int) {
	/** The enabled sources: order, pin, disable, settings. */
	SOURCES(R.string.sources_tab_sources),

	/** Mihon extensions: install, update, uninstall, repositories. */
	MIHON(R.string.sources_tab_mihon),

	/** The sources built into the app that are not enabled yet. */
	KOTATSU(R.string.sources_tab_kotatsu),
}

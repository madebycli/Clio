package io.github.landwarderer.futon.core.prefs

import androidx.annotation.Keep

/** The main screens that show the Continue button. */
@Keep
enum class ContinueScreens {

	/** Only the History tab, as in Futon. When another tab opens, the button leaves and the dock takes its room. */
	HISTORY,

	/** Every main screen. */
	ALL,
}

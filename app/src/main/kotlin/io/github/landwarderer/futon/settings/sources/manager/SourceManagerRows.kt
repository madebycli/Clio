package io.github.landwarderer.futon.settings.sources.manager

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.SourceOrigin
import io.github.landwarderer.futon.core.model.titleResId
import io.github.landwarderer.futon.databinding.ItemSourceManagerBinding
import org.koitharu.kotatsu.parsers.model.ContentType

/** Hides everything optional of a row before it is bound, so recycled rows never keep a button of another kind. */
internal fun ItemSourceManagerBinding.resetRow() {
	root.alpha = 1f
	root.isActivated = false
	setIndented(false)
	imageViewIcon.isVisible = true
	textViewTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
	textViewBadge.isVisible = false
	textViewSubtitle.isVisible = true
	textViewError.isVisible = false
	progress.isVisible = false
	buttonAction.isVisible = false
	buttonIcon.isVisible = false
	buttonSecondary.isVisible = false
	switchEnabled.isVisible = false
	switchEnabled.setOnCheckedChangeListener(null)
	buttonExpand.isVisible = false
	buttonMenu.isVisible = false
}

/** The row's one action as an icon (install, update, add, cancel), named by [labelRes] for screen readers. */
internal fun ItemSourceManagerBinding.setIconAction(@DrawableRes iconRes: Int, @StringRes labelRes: Int) {
	val label = root.context.getString(labelRes)
	buttonIcon.isVisible = true
	buttonIcon.setIconResource(iconRes)
	buttonIcon.contentDescription = label
	buttonIcon.tooltipText = label
}

/** Moves a row to the right, under the group or package it belongs to. */
internal fun ItemSourceManagerBinding.setIndented(isIndented: Boolean) {
	spaceIndent.isVisible = isIndented
	spaceIndent.updateLayoutParams {
		width = if (isIndented) root.resources.getDimensionPixelSize(R.dimen.source_manager_indent) else 0
	}
}

/** Turns the expand arrow of a group or package, with an animation unless the row is bound for the first time. */
internal fun ItemSourceManagerBinding.setExpanded(isExpanded: Boolean, animate: Boolean) {
	val rotation = if (isExpanded) 180f else 0f
	buttonExpand.contentDescription = root.context.getString(if (isExpanded) R.string.collapse else R.string.expand)
	if (animate) {
		buttonExpand.animate().rotation(rotation).setDuration(
			root.resources.getInteger(android.R.integer.config_shortAnimTime).toLong(),
		).start()
	} else {
		buttonExpand.animate().cancel()
		buttonExpand.rotation = rotation
	}
}

/** "Mihon · Manga · Deutsch": where a source comes from, what it offers and its language. */
internal fun sourceRowSummary(
	context: Context,
	origin: SourceOrigin?,
	contentType: ContentType?,
	languageName: String?,
): String = listOfNotNull(
	origin?.let { context.getString(it.labelResId) },
	contentType?.let { context.getString(it.titleResId) },
	languageName,
).joinToString(SUMMARY_SEPARATOR)

internal val SourceOrigin.labelResId: Int
	get() = when (this) {
		SourceOrigin.BUILT_IN -> R.string.sources_tab_kotatsu
		SourceOrigin.MIHON_EXTENSION -> R.string.sources_tab_mihon
	}

internal const val SUMMARY_SEPARATOR = " · "

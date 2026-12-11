// Adapted from Kototoro settings/sources/extensions/ExtensionBatchUpdateStateMachine.kt
// at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: progress counters for the list.
// Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.settings.sources.manager.mihon

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * "Update all": installs the queued packages one after another. Each package is downloaded, handed to the system
 * installer and only then is the next one started, so there is never more than one installer prompt.
 */
internal class ExtensionBatchUpdateStateMachine {

	private val pendingPackages = ArrayDeque<String>()
	private val inProgressMutable = MutableStateFlow(false)

	val inProgress: StateFlow<Boolean> = inProgressMutable.asStateFlow()

	var currentPackage: String? = null
		private set

	var awaitingInstallerResult: Boolean = false
		private set

	var total: Int = 0
		private set

	var done: Int = 0
		private set

	val queued: List<String>
		get() = pendingPackages.toList()

	fun start(packages: List<String>): Boolean {
		val distinct = packages.distinct()
		if (distinct.isEmpty() || inProgress.value) return false
		pendingPackages.clear()
		pendingPackages.addAll(distinct)
		total = distinct.size
		done = 0
		inProgressMutable.value = true
		return true
	}

	fun beginInstall(packageName: String) {
		currentPackage = packageName
		awaitingInstallerResult = false
	}

	fun markInstallerIntentDispatched() {
		awaitingInstallerResult = true
	}

	fun shouldCancelCurrent(packageName: String): Boolean {
		return inProgress.value && currentPackage == packageName
	}

	fun cancel(onCancelDownload: (String) -> Unit) {
		if (!inProgress.value) return
		inProgressMutable.value = false
		pendingPackages.clear()
		currentPackage?.takeIf { !awaitingInstallerResult }?.let(onCancelDownload)
		currentPackage = null
		awaitingInstallerResult = false
	}

	fun finishCurrentInstall(): NextAction {
		if (currentPackage != null) {
			done++
		}
		currentPackage = null
		awaitingInstallerResult = false
		return nextAction()
	}

	fun nextAction(): NextAction {
		if (!inProgress.value || currentPackage != null) {
			return finishIfIdle()
		}
		if (pendingPackages.isNotEmpty()) {
			return NextAction.InstallNext(pendingPackages.removeFirst())
		}
		return finishIfIdle()
	}

	private fun finishIfIdle(): NextAction {
		return if (inProgress.value && currentPackage == null && pendingPackages.isEmpty()) {
			inProgressMutable.value = false
			NextAction.Completed
		} else {
			NextAction.None
		}
	}

	sealed interface NextAction {
		data object None : NextAction
		data object Completed : NextAction
		data class InstallNext(val packageName: String) : NextAction
	}
}

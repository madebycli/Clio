// Adapted from Kototoro app/src/test/kotlin/org/skepsun/kototoro/settings/sources/extensions/
// ExtensionBatchUpdateStateMachineTest.kt at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: JUnit 4,
// progress counters. Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.settings.sources.manager.mihon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionBatchUpdateStateMachineTest {

	@Test
	fun `completed installs advance through queued packages then finish`() {
		val machine = ExtensionBatchUpdateStateMachine()

		assertTrue(machine.start(listOf("pkg.one", "pkg.two")))
		assertTrue(machine.inProgress.value)

		assertEquals(
			ExtensionBatchUpdateStateMachine.NextAction.InstallNext("pkg.one"),
			machine.nextAction(),
		)

		machine.beginInstall("pkg.one")
		machine.markInstallerIntentDispatched()

		assertEquals(
			ExtensionBatchUpdateStateMachine.NextAction.InstallNext("pkg.two"),
			machine.finishCurrentInstall(),
		)

		machine.beginInstall("pkg.two")
		machine.markInstallerIntentDispatched()

		assertEquals(
			ExtensionBatchUpdateStateMachine.NextAction.Completed,
			machine.finishCurrentInstall(),
		)
		assertFalse(machine.inProgress.value)
	}

	@Test
	fun `cancel stops in-progress batch and invokes cancel callback only before installer handoff`() {
		val cancelled = mutableListOf<String>()
		val machine = ExtensionBatchUpdateStateMachine()

		machine.start(listOf("pkg.one"))
		machine.beginInstall("pkg.one")

		machine.cancel(cancelled::add)

		assertEquals(listOf("pkg.one"), cancelled)
		assertFalse(machine.inProgress.value)
		assertEquals(ExtensionBatchUpdateStateMachine.NextAction.None, machine.nextAction())
	}

	@Test
	fun `cancel does not cancel package download after installer intent is dispatched`() {
		val cancelled = mutableListOf<String>()
		val machine = ExtensionBatchUpdateStateMachine()

		machine.start(listOf("pkg.one"))
		machine.beginInstall("pkg.one")
		machine.markInstallerIntentDispatched()

		machine.cancel(cancelled::add)

		assertTrue(cancelled.isEmpty())
		assertFalse(machine.inProgress.value)
	}

	@Test
	fun `counters follow the steps and an empty or second start is refused`() {
		val machine = ExtensionBatchUpdateStateMachine()

		assertFalse(machine.start(emptyList()))
		assertTrue(machine.start(listOf("pkg.one", "pkg.two", "pkg.one")))
		assertEquals(2, machine.total)
		assertFalse(machine.start(listOf("pkg.three")))

		val first = machine.nextAction() as ExtensionBatchUpdateStateMachine.NextAction.InstallNext
		assertEquals(listOf("pkg.two"), machine.queued)
		machine.beginInstall(first.packageName)
		assertEquals(0, machine.done)
		machine.finishCurrentInstall()
		assertEquals(1, machine.done)
	}

	@Test
	fun `a package skipped before it began does not count as done`() {
		val machine = ExtensionBatchUpdateStateMachine()
		machine.start(listOf("pkg.one", "pkg.two"))
		machine.nextAction()

		// No compatible version: the step ends without beginInstall.
		assertEquals(
			ExtensionBatchUpdateStateMachine.NextAction.InstallNext("pkg.two"),
			machine.finishCurrentInstall(),
		)
		assertEquals(0, machine.done)
	}
}

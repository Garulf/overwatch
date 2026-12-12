package com.garulf.overwatch

import androidx.test.platform.app.InstrumentationRegistry
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.PickerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ManagedProfileTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = (context.applicationContext as OverwatchApp).container

    private fun requireTrial() {
        assumeTrue(context.packageName == "com.garulf.overwatch.managedtrial")
        assumeTrue(InstrumentationRegistry.getArguments().getString("managedTrial") == "true")
    }

    @Test
    fun createAndSwitch() = runBlocking {
        requireTrial()
        check(app.managedUsers.primary)
        val repo = app.profileRepository
        val person = repo.profiles.first().singleOrNull { it.name == NAME }
            ?: (repo.add(NAME) as ProfileChange.Done).profile
        if (person.id !in app.managedUsers.linked.value) {
            repo.setPin(person.id, "1234")
            app.managedUsers.create(person)
        }
        val vm = withContext(Dispatchers.Main) {
            app.pickerViewModelFactory().create(PickerViewModel::class.java)
        }
        withTimeout(5_000) {
            vm.active.first { it != null }
            vm.profiles.first { list -> list.any { it.id == person.id && it.hasPin } }
        }
        withContext(Dispatchers.Main) {
            vm.open()
            vm.pick(person.id)
            assertTrue(vm.state.value is PickerState.EnteringPin)
            (1..4).forEach(vm::digit)
        }
        val result = withTimeout(100_000) {
            vm.state.first { it is PickerState.Choosing || it is PickerState.Hidden }
        }
        assertEquals(PickerState.Choosing(false, person.id), result)
    }

    @Test
    fun verifySeparateUserAndPickOwner() = runBlocking {
        requireTrial()
        check(app.managedUsers.secondary)
        assertEquals(NAME, app.profileRepository.profiles.first().single().name)
        val vm = withContext(Dispatchers.Main) {
            app.pickerViewModelFactory().create(PickerViewModel::class.java).also { it.open() }
        }
        val current = withTimeout(12_000) { vm.profiles.first { it.isNotEmpty() } }.single { it.name == NAME }
        assertEquals(current.id, vm.active.value)
        withContext(Dispatchers.Main) { vm.pick(current.id) }
        assertEquals(PickerState.Hidden, vm.state.value)
        check(context.getSystemService(android.os.UserManager::class.java)!!.isUserForeground)
        withContext(Dispatchers.Main) { vm.open() }
        withTimeout(12_000) { vm.profiles.first { it.isNotEmpty() } }
        withContext(Dispatchers.Main) { vm.pick(OWNER_PROFILE) }
        withTimeout(15_000) { vm.state.first { it == PickerState.Hidden } }
        Unit
    }

    @Test
    fun releaseTrialOwner() = runBlocking {
        requireTrial()
        check(app.managedUsers.primary)
        app.managedUsers.release()
        check(!app.managedUsers.primary)
    }

    @Test
    fun removeTrialUser() = runBlocking {
        requireTrial()
        check(app.managedUsers.primary)
        val person = app.profileRepository.profiles.first().single { it.name == NAME }
        check(app.managedUsers.linked.value == setOf(person.id))
        app.managedUsers.remove(person.id)
        assertTrue(app.managedUsers.linked.value.isEmpty())
    }

    private companion object {
        const val NAME = "Profile trial"
    }
}

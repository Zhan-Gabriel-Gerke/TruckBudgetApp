package com.truckbudget.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Runs `viewModelScope` (which uses `Dispatchers.Main`) on a test dispatcher. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)

    private val viewModels = mutableListOf<ViewModel>()

    /** Registers [viewModel] for [stopViewModels]. */
    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { viewModels += it }

    /**
     * Cancels every tracked ViewModel and waits for its coroutines to end. Call it before closing
     * a database: a query still running on a background thread would otherwise fail on the closed
     * database, and `runTest` would blame the next test for it.
     */
    fun stopViewModels() = runBlocking {
        withTimeout(10_000) {
            viewModels.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        }
        viewModels.clear()
    }

    override fun finished(description: Description) = Dispatchers.resetMain()
}

package dev.bunnyloader.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
internal val MediaDispatcher = Dispatchers.IO.limitedParallelism(2)

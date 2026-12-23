package com.kaori.shared.core.util

actual fun <T> synchronizedBlock(lock: Any, block: () -> T): T = synchronized(lock, block)

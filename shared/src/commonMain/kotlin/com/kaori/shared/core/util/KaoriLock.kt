package com.kaori.shared.core.util

expect fun <T> synchronizedBlock(lock: Any, block: () -> T): T

package com.kaori.shared.core.index

import com.kaori.shared.core.data.DesktopSettingsStorage
import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.data.kaoriDataDir
import java.io.File

actual fun createLibraryCatalogStorage(): KaoriSettingsStorage =
    DesktopSettingsStorage(File(kaoriDataDir(), "library_catalog.json"))

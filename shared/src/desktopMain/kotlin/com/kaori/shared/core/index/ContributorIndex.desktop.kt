package com.kaori.shared.core.index

import com.kaori.shared.core.data.DesktopSettingsStorage
import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.data.kaoriDataDir
import java.io.File

actual fun createContributorIndexStorage(): KaoriSettingsStorage =
    DesktopSettingsStorage(File(kaoriDataDir(), "contributor_index.json"))

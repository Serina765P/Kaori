package com.kaori.shared.core.playback

import com.kaori.shared.core.data.DesktopSettingsStorage
import com.kaori.shared.core.data.KaoriSettingsStorage
import com.kaori.shared.core.data.kaoriDataDir
import java.io.File

actual fun createPlaybackSessionStorage(): KaoriSettingsStorage =
    DesktopSettingsStorage(File(kaoriDataDir(), "playback_session.json"))

package com.framelock.app

import android.content.res.AssetManager
import com.framelock.core.model.ShotLibrary
import com.framelock.core.model.ShotType

internal object AssetShotLibrary {
    fun load(assets: AssetManager): List<ShotType> =
        assets.open("shot_library.json").bufferedReader().use { ShotLibrary.fromJson(it.readText()) }
}

package com.example.emirtv.data.repository

import com.example.emirtv.R
import com.example.emirtv.i18n.AppStrings
import com.example.emirtv.parental.IptvAdultAccess
import kotlinx.coroutines.CancellationException

internal class M3UVisibility(private val access: IptvAdultAccess, private val categories: List<String>) {
    val key = access.unlocked
    val blocked = if (key) emptyList() else categories
    fun checkCurrent() {
        if (access.unlocked != key) throw CancellationException(AppStrings.get(R.string.importer_visibility_changed))
    }
}

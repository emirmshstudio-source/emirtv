package com.example.emirtv.player

import com.example.emirtv.model.Channel
import com.example.emirtv.model.SourceTestResult
import com.example.emirtv.model.StreamSource

fun interface StreamSourceTester {
    suspend fun test(channel: Channel, source: StreamSource): SourceTestResult
}

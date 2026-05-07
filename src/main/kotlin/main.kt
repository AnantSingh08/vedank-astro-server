package com.vedank

import com.vedank.config.configureSerialization
import com.vedank.config.configureWebSockets

import io.ktor.server.engine.*
import io.ktor.server.application.*

fun main(args: Array<String>) {
    io.ktor.server.netty.EngineMain.main(args)
}

fun Application.module() {
    configureSerialization()
    configureWebSockets()
    configureRouting()
    configureStatusPages()
}
package dev.bunnyloader.util

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.serialization.SerializationException

fun networkMessage(error: Throwable): String = when (error) {
    is UnknownHostException, is ConnectException ->
        "sem conexão com a internet"
    is SocketTimeoutException -> "a conexão demorou demais; tente de novo"
    is javax.net.ssl.SSLException -> "conexão segura recusada (confira a data do celular)"
    is SerializationException -> "o catálogo online veio num formato que este app não lê"
    else -> error.message ?: error.javaClass.simpleName
}

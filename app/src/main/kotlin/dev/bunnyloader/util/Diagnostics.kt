package dev.bunnyloader.util

import android.util.Log
import java.lang.reflect.InvocationTargetException

const val TAG = "BunnyLoader"

fun Throwable.rootCause(): Throwable {
    var current = this
    val seen = HashSet<Throwable>()
    while (seen.add(current)) {
        val next = when (current) {
            is InvocationTargetException -> current.targetException
            is ExceptionInInitializerError -> current.cause
            else -> null
        } ?: break
        current = next
    }
    return current
}

fun Throwable.describe(): String {
    val root = rootCause()
    val name = root.javaClass.simpleName.ifEmpty { root.javaClass.name }
    return root.message?.let { "$name: $it" } ?: name
}

fun logFailure(what: String, t: Throwable) {
    Log.e(TAG, "FAILED: $what -> ${t.describe()}", t)
    var cause: Throwable? = t
    var depth = 0
    while (cause != null && depth < 8) {
        Log.e(TAG, "  [cause $depth] ${cause.javaClass.name}: ${cause.message}")
        val next = if (cause is InvocationTargetException) cause.targetException else cause.cause
        if (next === cause) break
        cause = next
        depth++
    }
}

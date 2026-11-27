package com.nemesisbridge.common

import java.util.concurrent.CopyOnWriteArrayList

enum class LogLevel { INFO, SUCCESS, WARNING, ERROR }

data class LogEntry(
    val timestampMillis: Long,
    val level: LogLevel,
    val module: String,
    val message: String,
)

/** Operation log shared by all engine modules. Implementations must be thread-safe. */
interface OperationLog {
    fun log(level: LogLevel, module: String, message: String)

    fun info(module: String, message: String) = log(LogLevel.INFO, module, message)
    fun success(module: String, message: String) = log(LogLevel.SUCCESS, module, message)
    fun warn(module: String, message: String) = log(LogLevel.WARNING, module, message)
    fun error(module: String, message: String) = log(LogLevel.ERROR, module, message)

    companion object {
        val NONE: OperationLog = object : OperationLog {
            override fun log(level: LogLevel, module: String, message: String) = Unit
        }
    }
}

open class MemoryLog(private val clock: () -> Long = System::currentTimeMillis) : OperationLog {
    private val entries = CopyOnWriteArrayList<LogEntry>()

    override fun log(level: LogLevel, module: String, message: String) {
        val entry = LogEntry(clock(), level, module, message)
        entries.add(entry)
        onEntry(entry)
    }

    protected open fun onEntry(entry: LogEntry) = Unit

    fun snapshot(): List<LogEntry> = entries.toList()
    fun clear() = entries.clear()
}

/** Result of one validation step, shown to the user in the analyzer. */
enum class CheckStatus { PASS, WARN, FAIL, INFO }

data class CheckResult(
    val id: String,
    val title: String,
    val status: CheckStatus,
    val detail: String,
)

fun List<CheckResult>.hasFailures(): Boolean = any { it.status == CheckStatus.FAIL }

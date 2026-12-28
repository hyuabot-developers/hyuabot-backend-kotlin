package app.hyuabot.backend.shuttle.exception

class InvalidShuttleTemporaryTimetableException(
    override val message: String,
) : RuntimeException(message)
